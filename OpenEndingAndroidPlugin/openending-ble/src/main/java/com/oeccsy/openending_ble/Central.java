package com.oeccsy.openending_ble;

import static android.content.Context.BLUETOOTH_SERVICE;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanFilter;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelUuid;
import android.util.Log;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

public class Central {

    private static final String TAG = "OpenEnding";
    private static final long SCAN_TIMEOUT_MILLIS = 2 * 60 * 1000;
    // 안드로이드 MTU 최대값
    private static final int REQUESTED_MTU = 517;
    private static final int DEFAULT_MTU = 23;

    private static Central instance;

    private BluetoothManager bluetoothManager;
    private BluetoothAdapter bluetoothAdapter;
    // BLE 작업을 메인 스레드에서 차례로 실행하는 큐
    private final Handler bleHandler = new Handler(Looper.getMainLooper());

    private ArrayList<BluetoothDevice> scanResults = new ArrayList<BluetoothDevice>();
    private HashMap<String, BluetoothGatt> connectedGATT = new HashMap();
    // 조각 크기(MTU - 3) 계산용ekdma
    private HashMap<String, Integer> mtuByDevice = new HashMap();
    private HashMap<String, SendQueue> sendQueues = new HashMap<>();
    private HashMap<String, PacketMerger> packetMergers = new HashMap<>();
    private final PacketSplitter packetSplitter = new PacketSplitter();
    private BleEventListener listener;

    public static Central getInstance() {
        if (instance == null) {
            instance = new Central();
        }
        return instance;
    }

    public void setListener(BleEventListener listener) {
        this.listener = listener;
    }

    public void requestInitBluetoothSystem() {
        bleHandler.post(this::initBluetoothSystem);
    }

    private void initBluetoothSystem() {
        bluetoothManager = (BluetoothManager) UnityContext.getContext().getSystemService(BLUETOOTH_SERVICE);
        bluetoothAdapter = BluetoothAdapter.getDefaultAdapter();

        for(BluetoothGatt gatt : connectedGATT.values()) {
            gatt.disconnect();
            gatt.close();
        }
        connectedGATT.clear();
        mtuByDevice.clear();
        sendQueues.clear();
        packetMergers.clear();

        Log.i(TAG, "Init BluetoothLE System");
    }

    public void requestStartScanning(String deviceName) {
        bleHandler.post(() -> startScanning(deviceName));
    }

    private void startScanning(String deviceName) {
        if (!bluetoothAdapter.isEnabled()) return;
        bluetoothAdapter.setName(deviceName);

        BluetoothLeScanner scanner = bluetoothAdapter.getBluetoothLeScanner();

        ScanFilter scanFilter = new ScanFilter.Builder()
                .setServiceUuid(new ParcelUuid(GameProfile.GAME_SERVICE))
                .build();

        ArrayList<ScanFilter> scanFilters = new ArrayList<ScanFilter>();
        scanFilters.add(scanFilter);

        ScanSettings scanSettings = new ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_POWER)
                .build();

        scanResults.clear();

        bleHandler.postDelayed(this::stopScanning, SCAN_TIMEOUT_MILLIS);

        scanner.startScan(scanFilters, scanSettings, scanCallback);

        Log.i(TAG, "Central Start Scan");
    }

    public void requestStopScanning() {
        bleHandler.post(this::stopScanning);
    }

    private void stopScanning() {
        BluetoothLeScanner scanner = bluetoothAdapter.getBluetoothLeScanner();
        scanner.stopScan(scanCallback);

        Log.i(TAG, "Central Stop Scan");
    }

    private final ScanCallback scanCallback = new ScanCallback() {
        @Override
        public void onScanResult(int callbackType, ScanResult result) {
            super.onScanResult(callbackType, result);

            for (BluetoothDevice existDevice : scanResults) {
                if (result.getDevice().getAddress().equals(existDevice.getAddress())) return;
            }

            BluetoothDevice device = result.getDevice();
            scanResults.add(device);
            // LE로만 연결하고, 콜백은 bleHandler에서 받는다
            device.connectGatt(UnityContext.getContext(), false, bluetoothGattCallBack, BluetoothDevice.TRANSPORT_LE, BluetoothDevice.PHY_LE_1M_MASK, bleHandler);

            Log.i(TAG, "Scan Target Found : " + result.getDevice().getAddress());
        }

        @Override
        public void onScanFailed(int errorCode) {
            super.onScanFailed(errorCode);
            listener.onScanFailed(errorCode);

            Log.i(TAG, "Scan Fail : " + errorCode);
        }
    };

    private BluetoothGattCallback bluetoothGattCallBack = new BluetoothGattCallback() {

        // ① 연결됨 → MTU 변경 요청
        @Override
        public void onConnectionStateChange(BluetoothGatt gatt, int status, int newState) {
            super.onConnectionStateChange(gatt, status, newState);

            if (status != BluetoothGatt.GATT_SUCCESS) {
                gatt.close();
                connectedGATT.remove(gatt.getDevice().getName());
                mtuByDevice.remove(gatt.getDevice().getName());
                sendQueues.remove(gatt.getDevice().getName());
                packetMergers.remove(gatt.getDevice().getName());
                listener.onDeviceDisconnected(gatt.getDevice().getName(), status);

                Log.i(TAG, "GATT Failure, status : " + status);
                return;
            }

            switch(newState) {
                case BluetoothProfile.STATE_CONNECTED :
                    connectedGATT.put(gatt.getDevice().getName(), gatt);
                    sendQueues.put(gatt.getDevice().getName(), new SendQueue());
                    packetMergers.put(gatt.getDevice().getName(), new PacketMerger());
                    // 요청이 거절되면 콜백이 오지 않으므로 바로 진행
                    boolean isRequested = gatt.requestMtu(REQUESTED_MTU);
                    if (!isRequested) {
                        mtuByDevice.put(gatt.getDevice().getName(), DEFAULT_MTU);
                        gatt.discoverServices();
                    }

                    Log.i(TAG, "Connect : " + gatt.getDevice().getName());
                    break;
                case BluetoothProfile.STATE_DISCONNECTED :
                    gatt.close();
                    connectedGATT.remove(gatt.getDevice().getName());
                    mtuByDevice.remove(gatt.getDevice().getName());
                    sendQueues.remove(gatt.getDevice().getName());
                    packetMergers.remove(gatt.getDevice().getName());
                    listener.onDeviceDisconnected(gatt.getDevice().getName(), status);

                    Log.i(TAG, "Disconnect : " + gatt.getDevice().getName());
                    break;
            }
        }

        // ② MTU 변경 완료 → 서비스 탐색 요청 (실패해도 진행)
        @Override
        public void onMtuChanged(BluetoothGatt gatt, int mtu, int status) {
            super.onMtuChanged(gatt, mtu, status);

            switch(status) {
                case BluetoothGatt.GATT_SUCCESS:
                    mtuByDevice.put(gatt.getDevice().getName(), mtu);
                    Log.i(TAG, "mtu 변경 성공 : " + mtu);
                    break;
                default:
                    mtuByDevice.put(gatt.getDevice().getName(), DEFAULT_MTU);
                    Log.i(TAG, "mtu 변경 실패, 기본 MTU로 진행 : " + status);
                    break;
            }

            gatt.discoverServices();
        }

        // ③ 서비스 탐색 완료 → indicate 구독 요청
        @Override
        public void onServicesDiscovered(BluetoothGatt gatt, int status) {

            switch(status) {
                case BluetoothGatt.GATT_SUCCESS:
                    Log.i(TAG, "service 발견 성공 : " + gatt.getDevice().getName());

                    BluetoothGattService service = gatt.getService(GameProfile.GAME_SERVICE);
                    BluetoothGattCharacteristic characteristic = service.getCharacteristic(GameProfile.CHARACTERISTIC_GAME_DATA);
                    gatt.setCharacteristicNotification(characteristic, true);

                    BluetoothGattDescriptor descriptor = characteristic.getDescriptor(GameProfile.CLIENT_CHARACTERISTIC_CONFIG);
                    descriptor.setValue(BluetoothGattDescriptor.ENABLE_INDICATION_VALUE);
                    gatt.writeDescriptor(descriptor);

                    Log.i(TAG, "descriptor 설정 : " + gatt.getDevice().getName());
                    break;
                default:
                    // 반쯤 연결된 상태로 남지 않게 끊는다
                    gatt.disconnect();
                    Log.i(TAG, "service 발견 실패 : " + gatt.getDevice().getName());
                    break;
            }
        }

        // ④ indicate 구독 완료 → Unity에 연결 알림
        @Override
        public void onDescriptorWrite(BluetoothGatt gatt, BluetoothGattDescriptor descriptor, int status) {
            super.onDescriptorWrite(gatt, descriptor, status);

            switch(status) {
                case BluetoothGatt.GATT_SUCCESS:
                    listener.onDeviceConnected(gatt.getDevice().getName());
                    Log.i(TAG, "descriptor 설정 완료 : " + gatt.getDevice().getName());
                    break;
                default:
                    gatt.disconnect();
                    Log.i(TAG, "descriptor 설정 실패 : " + gatt.getDevice().getName());
                    break;
            }
        }

        //P->C 수신
        @Override
        public void onCharacteristicChanged(BluetoothGatt gatt, BluetoothGattCharacteristic characteristic) {
            super.onCharacteristicChanged(gatt, characteristic);
            Log.i(TAG, "onCharacteristicChanged");

            PacketMerger merger = packetMergers.get(gatt.getDevice().getName());
            if (merger == null) return;

            byte[] data = merger.add(characteristic.getValue());
            if (data == null) return;

            listener.onDataReceived(gatt.getDevice().getName(), data);
        }

        @Override
        public void onCharacteristicWrite(BluetoothGatt gatt, BluetoothGattCharacteristic characteristic, int status) {
            super.onCharacteristicWrite(gatt, characteristic, status);

            Log.i(TAG, "onCharacteristicWrite  : " + status);
            switch(status) {
                case BluetoothGatt.GATT_SUCCESS :
                    Log.i(TAG, "Write Success : " + gatt.getDevice().getAddress());
                    break;
                case BluetoothGatt.GATT_FAILURE :
                    Log.i(TAG, "Write Fail : " + gatt.getDevice().getAddress());
                    break;
            }

            // 실패한 데이터는 버리고 다음으로 넘어간다
            sendNext(gatt.getDevice().getName());
        }

        @Override
        public void onCharacteristicRead(BluetoothGatt gatt, BluetoothGattCharacteristic characteristic, int status) {
            super.onCharacteristicRead(gatt, characteristic, status);
            Log.i(TAG, "Read Success : " + characteristic.getValue());

            switch(status) {
                case BluetoothGatt.GATT_SUCCESS :
                    Log.i(TAG, "Read Success : " + gatt.getDevice().getAddress());
                    break;
                case BluetoothGatt.GATT_FAILURE :
                    Log.i(TAG, "Read Fail : " + gatt.getDevice().getAddress());
                    break;
            }
        }
    };

    public void requestWrite(String deviceName, byte[] data) {
        bleHandler.post(() -> write(deviceName, data));
    }

    // Central -> Peripheral 송신
    private void write(String deviceName, byte[] data) {
        SendQueue queue = sendQueues.get(deviceName);
        if (queue == null) {
            Log.i(TAG, "Write 건너뜀, 연결되지 않은 기기 : " + deviceName);
            return;
        }

        int mtu = mtuByDevice.getOrDefault(deviceName, DEFAULT_MTU);
        List<byte[]> packets = packetSplitter.split(data, mtu);
        if (packets.isEmpty()) {
            Log.i(TAG, "Write 건너뜀, 데이터가 너무 큼 : " + data.length);
            return;
        }

        for (byte[] packet : packets) {
            queue.add(packet);
        }
        if (!queue.isSending()) sendNext(deviceName);
    }

    private void sendNext(String deviceName) {
        SendQueue queue = sendQueues.get(deviceName);
        if (queue == null) return;

        byte[] data = queue.poll();
        if (data == null) return;

        BluetoothGatt gatt = connectedGATT.get(deviceName);
        BluetoothGattService service = gatt.getService(GameProfile.GAME_SERVICE);
        BluetoothGattCharacteristic characteristic = service.getCharacteristic(GameProfile.CHARACTERISTIC_GAME_DATA);

        characteristic.setValue(data);
        characteristic.setWriteType(BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT);

        boolean isRequested = gatt.writeCharacteristic(characteristic);
        if (!isRequested) {
            Log.i(TAG, "Write 거절됨 : " + deviceName);
            sendNext(deviceName);
        }
    }
}
