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
import android.bluetooth.BluetoothStatusCodes;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanFilter;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.os.Build;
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
    private static final long RETRY_DELAY_MILLIS = 500;

    private static Central instance;

    private BluetoothManager bluetoothManager;
    private BluetoothAdapter bluetoothAdapter;
    // BLE 작업을 메인 스레드에서 차례로 실행하는 큐
    private final Handler bleHandler = new Handler(Looper.getMainLooper());
    // 같은 객체여야 removeCallbacks로 예약한 타이머를 취소할 수 있다
    private final Runnable scanTimeoutTask = this::handleScanTimeout;

    // 광고에 실린 ID를 주소와 짝지어 둔다. GATT 콜백은 주소로 오기 때문이다
    private HashMap<String, Integer> deviceIdByAddress = new HashMap<>();
    private HashMap<Integer, BluetoothGatt> connectedGATT = new HashMap<>();
    private HashMap<Integer, Integer> mtuByDevice = new HashMap<>();
    private HashMap<Integer, SendQueue> sendQueues = new HashMap<>();
    private HashMap<Integer, PacketMerger> packetMergers = new HashMap<>();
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
        releaseBluetoothSystem();

        bluetoothManager = (BluetoothManager) UnityContext.getContext().getSystemService(BLUETOOTH_SERVICE);
        bluetoothAdapter = bluetoothManager.getAdapter();

        Log.i(TAG, "Init BluetoothLE System");
    }

    public void requestReleaseBluetoothSystem() {
        bleHandler.post(this::releaseBluetoothSystem);
    }

    private void releaseBluetoothSystem() {
        bleHandler.removeCallbacks(scanTimeoutTask);
        if (bluetoothAdapter != null) stopScanning();

        for (BluetoothGatt gatt : connectedGATT.values()) {
            gatt.disconnect();
            gatt.close();
        }
        connectedGATT.clear();
        deviceIdByAddress.clear();
        mtuByDevice.clear();
        sendQueues.clear();
        packetMergers.clear();

        Log.i(TAG, "Release BluetoothLE System");
    }

    public void requestStartScanning() {
        bleHandler.post(this::startScanning);
    }

    private void startScanning() {
        if (!bluetoothAdapter.isEnabled()) return;

        BluetoothLeScanner scanner = bluetoothAdapter.getBluetoothLeScanner();

        ScanFilter scanFilter = new ScanFilter.Builder()
                .setServiceUuid(new ParcelUuid(GameProfile.GAME_SERVICE))
                .build();

        ArrayList<ScanFilter> scanFilters = new ArrayList<ScanFilter>();
        scanFilters.add(scanFilter);

        ScanSettings scanSettings = new ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .build();

        bleHandler.removeCallbacks(scanTimeoutTask);
        bleHandler.postDelayed(scanTimeoutTask, SCAN_TIMEOUT_MILLIS);

        scanner.startScan(scanFilters, scanSettings, scanCallback);

        Log.i(TAG, "Central Start Scan");
    }

    public void requestStopScanning() {
        bleHandler.post(this::stopScanning);
    }

    private void stopScanning() {
        // 어떤 경로로 멈추든 시간 초과 예약도 같이 취소한다
        bleHandler.removeCallbacks(scanTimeoutTask);

        BluetoothLeScanner scanner = bluetoothAdapter.getBluetoothLeScanner();
        if (scanner == null) return;
        scanner.stopScan(scanCallback);

        Log.i(TAG, "Central Stop Scan");
    }

    private void handleScanTimeout() {
        stopScanning();
        listener.onScanTimeout();
    }

    private final ScanCallback scanCallback = new ScanCallback() {
        @Override
        public void onScanResult(int callbackType, ScanResult result) {
            super.onScanResult(callbackType, result);

            BluetoothDevice device = result.getDevice();
            if (deviceIdByAddress.containsKey(device.getAddress())) return;

            byte[] serviceData = result.getScanRecord().getServiceData(new ParcelUuid(GameProfile.GAME_SERVICE));
            if (serviceData == null || serviceData.length == 0) {
                // 스캔 응답이 광고보다 늦게 오면 ID가 없을 수 있다. 다음 결과를 기다린다
                Log.i(TAG, "ID 없는 광고 무시 : " + device.getAddress());
                return;
            }

            int deviceId = serviceData[0] & 0xFF;
            if (deviceIdByAddress.containsValue(deviceId)) {
                Log.i(TAG, "이미 연결된 ID 무시 : " + deviceId);
                return;
            }

            deviceIdByAddress.put(device.getAddress(), deviceId);
            // LE로만 연결하고, 콜백은 bleHandler에서 받는다
            device.connectGatt(UnityContext.getContext(), false, bluetoothGattCallBack, BluetoothDevice.TRANSPORT_LE, BluetoothDevice.PHY_LE_1M_MASK, bleHandler);

            Log.i(TAG, "Scan Target Found : " + result.getDevice().getAddress());
        }

        @Override
        public void onScanFailed(int errorCode) {
            super.onScanFailed(errorCode);
            // 실패 뒤에 시간 초과 알림이 또 가지 않게 예약을 취소한다
            bleHandler.removeCallbacks(scanTimeoutTask);
            listener.onScanFailed(errorCode);

            Log.i(TAG, "Scan Fail : " + errorCode);
        }
    };

    private BluetoothGattCallback bluetoothGattCallBack = new BluetoothGattCallback() {

        // ① 연결됨 → MTU 변경 요청
        @Override
        public void onConnectionStateChange(BluetoothGatt gatt, int status, int newState) {
            super.onConnectionStateChange(gatt, status, newState);
            int deviceId = getDeviceId(gatt);

            if (status != BluetoothGatt.GATT_SUCCESS) {
                gatt.close();
                connectedGATT.remove(deviceId);
                mtuByDevice.remove(deviceId);
                sendQueues.remove(deviceId);
                packetMergers.remove(deviceId);
                deviceIdByAddress.remove(gatt.getDevice().getAddress());
                listener.onDeviceDisconnected(deviceId, status);

                Log.i(TAG, "GATT Failure, status : " + status);
                return;
            }

            switch (newState) {
                case BluetoothProfile.STATE_CONNECTED :
                    connectedGATT.put(deviceId, gatt);
                    sendQueues.put(deviceId, new SendQueue());
                    packetMergers.put(deviceId, new PacketMerger());
                    // 요청이 거절되면 콜백이 오지 않으므로 바로 진행
                    boolean isRequested = gatt.requestMtu(REQUESTED_MTU);
                    if (!isRequested) {
                        mtuByDevice.put(deviceId, DEFAULT_MTU);
                        gatt.discoverServices();
                    }

                    Log.i(TAG, "Connect : " + deviceId);
                    break;
                case BluetoothProfile.STATE_DISCONNECTED :
                    gatt.close();
                    connectedGATT.remove(deviceId);
                    mtuByDevice.remove(deviceId);
                    sendQueues.remove(deviceId);
                    packetMergers.remove(deviceId);
                    deviceIdByAddress.remove(gatt.getDevice().getAddress());
                    listener.onDeviceDisconnected(deviceId, status);

                    Log.i(TAG, "Disconnect : " + deviceId);
                    break;
            }
        }

        // ② MTU 변경 완료 → 서비스 탐색 요청 (실패해도 진행)
        @Override
        public void onMtuChanged(BluetoothGatt gatt, int mtu, int status) {
            super.onMtuChanged(gatt, mtu, status);
            int deviceId = getDeviceId(gatt);

            switch (status) {
                case BluetoothGatt.GATT_SUCCESS:
                    mtuByDevice.put(deviceId, mtu);
                    Log.i(TAG, "MTU 변경 성공 : " + mtu);
                    break;
                default:
                    mtuByDevice.put(deviceId, DEFAULT_MTU);
                    Log.i(TAG, "MTU 변경 실패, 기본 MTU로 진행 : " + status);
                    break;
            }

            gatt.discoverServices();
        }

        // ③ 서비스 탐색 완료 → indicate 구독 요청
        @Override
        public void onServicesDiscovered(BluetoothGatt gatt, int status) {
            int deviceId = getDeviceId(gatt);

            switch (status) {
                case BluetoothGatt.GATT_SUCCESS:
                    Log.i(TAG, "Service 발견 성공 : " + deviceId);

                    BluetoothGattService service = gatt.getService(GameProfile.GAME_SERVICE);
                    BluetoothGattCharacteristic characteristic = service.getCharacteristic(GameProfile.CHARACTERISTIC_GAME_DATA);
                    gatt.setCharacteristicNotification(characteristic, true);

                    BluetoothGattDescriptor descriptor = characteristic.getDescriptor(GameProfile.CLIENT_CHARACTERISTIC_CONFIG);
                    byte[] value = BluetoothGattDescriptor.ENABLE_INDICATION_VALUE;
                    // 13(API 33)부터 값을 인자로 넘기는 API로 바뀌었다
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        gatt.writeDescriptor(descriptor, value);
                    } else {
                        descriptor.setValue(value);
                        gatt.writeDescriptor(descriptor);
                    }

                    Log.i(TAG, "Descriptor 설정 : " + deviceId);
                    break;
                default:
                    // 반쯤 연결된 상태로 남지 않게 끊는다
                    gatt.disconnect();
                    Log.i(TAG, "Service 발견 실패 : " + deviceId);
                    break;
            }
        }

        // ④ indicate 구독 완료 → Unity에 연결 알림
        @Override
        public void onDescriptorWrite(BluetoothGatt gatt, BluetoothGattDescriptor descriptor, int status) {
            super.onDescriptorWrite(gatt, descriptor, status);
            int deviceId = getDeviceId(gatt);

            switch (status) {
                case BluetoothGatt.GATT_SUCCESS:
                    listener.onDeviceConnected(deviceId);
                    Log.i(TAG, "Descriptor 설정 완료 : " + deviceId);
                    break;
                default:
                    gatt.disconnect();
                    Log.i(TAG, "Descriptor 설정 실패 : " + deviceId);
                    break;
            }
        }

        //P->C 수신
        // 13(API 33) 미만에서만 처리한다. 13부터는 아래 새 콜백도 같이 불려서 두 번 처리되지 않게 건너뛴다
        @Override
        public void onCharacteristicChanged(BluetoothGatt gatt, BluetoothGattCharacteristic characteristic) {
            super.onCharacteristicChanged(gatt, characteristic);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return;

            handleCharacteristicChanged(gatt, characteristic.getValue());
        }

        @Override
        public void onCharacteristicChanged(BluetoothGatt gatt, BluetoothGattCharacteristic characteristic, byte[] value) {
            super.onCharacteristicChanged(gatt, characteristic, value);
            handleCharacteristicChanged(gatt, value);
        }

        @Override
        public void onCharacteristicWrite(BluetoothGatt gatt, BluetoothGattCharacteristic characteristic, int status) {
            super.onCharacteristicWrite(gatt, characteristic, status);
            int deviceId = getDeviceId(gatt);

            Log.i(TAG, "onCharacteristicWrite  : " + status);
            switch (status) {
                case BluetoothGatt.GATT_SUCCESS :
                    Log.i(TAG, "Write Success : " + gatt.getDevice().getAddress());
                    break;
                case BluetoothGatt.GATT_FAILURE :
                    Log.i(TAG, "Write Fail : " + gatt.getDevice().getAddress());
                    break;
            }

            SendQueue queue = sendQueues.get(deviceId);
            if (queue == null) return;

            if (status != BluetoothGatt.GATT_SUCCESS) {
                handleSendFailure(deviceId);
                return;
            }

            if (queue.getFailCount() > 0) listener.onSendRecovered(deviceId);
            sendNext(deviceId);
        }
    };

    private void handleCharacteristicChanged(BluetoothGatt gatt, byte[] value) {
        int deviceId = getDeviceId(gatt);
        Log.i(TAG, "onCharacteristicChanged");

        PacketMerger merger = packetMergers.get(deviceId);
        if (merger == null) return;

        byte[] data = merger.add(value);
        if (data == null) return;

        listener.onDataReceived(deviceId, data);
    }

    private int getDeviceId(BluetoothGatt gatt) {
        String address = gatt.getDevice().getAddress();
        return deviceIdByAddress.get(address);
    }

    public void requestWrite(int deviceId, byte[] data) {
        bleHandler.post(() -> write(deviceId, data));
    }

    // Central -> Peripheral 송신
    private void write(int deviceId, byte[] data) {
        SendQueue queue = sendQueues.get(deviceId);
        if (queue == null) {
            Log.i(TAG, "Write 건너뜀, 연결되지 않은 기기 : " + deviceId);
            return;
        }

        int mtu = mtuByDevice.getOrDefault(deviceId, DEFAULT_MTU);
        List<byte[]> packets = packetSplitter.split(data, mtu);
        if (packets.isEmpty()) {
            Log.i(TAG, "Write 건너뜀, 데이터가 너무 큼 : " + data.length);
            return;
        }

        for (byte[] packet : packets) {
            queue.add(packet);
        }
        if (!queue.isSending()) sendNext(deviceId);
    }

    private void sendNext(int deviceId) {
        SendQueue queue = sendQueues.get(deviceId);
        if (queue == null) return;

        byte[] data = queue.poll();
        if (data == null) return;

        sendPacket(deviceId, data);
    }

    // 실패한 조각을 그 자리에서 다시 보낸다. 뒤 조각은 기다리므로 순서가 지켜진다
    private void resend(int deviceId) {
        SendQueue queue = sendQueues.get(deviceId);
        if (queue == null) return;

        byte[] data = queue.getCurrent();
        if (data == null) return;

        sendPacket(deviceId, data);
    }

    private void sendPacket(int deviceId, byte[] data) {
        BluetoothGatt gatt = connectedGATT.get(deviceId);
        BluetoothGattService service = gatt.getService(GameProfile.GAME_SERVICE);
        BluetoothGattCharacteristic characteristic = service.getCharacteristic(GameProfile.CHARACTERISTIC_GAME_DATA);

        // 13(API 33)부터 값을 인자로 넘기는 API로 바뀌었다
        boolean isRequested;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            int status = gatt.writeCharacteristic(characteristic, data, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT);
            isRequested = status == BluetoothStatusCodes.SUCCESS;
        } else {
            characteristic.setValue(data);
            characteristic.setWriteType(BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT);
            isRequested = gatt.writeCharacteristic(characteristic);
        }

        if (!isRequested) {
            Log.i(TAG, "Write 거절됨 : " + deviceId);
            handleSendFailure(deviceId);
        }
    }

    // 재시도 횟수를 넘으면 연결을 끊는다. 이후는 끊김 → 재접속 흐름이 맡는다
    private void handleSendFailure(int deviceId) {
        SendQueue queue = sendQueues.get(deviceId);
        boolean canRetry = queue.tryRetry();
        listener.onSendFailed(deviceId, queue.getFailCount());
        Log.i(TAG, "Write 실패 횟수 : " + queue.getFailCount() + ", 기기 : " + deviceId);

        if (!canRetry) {
            BluetoothGatt gatt = connectedGATT.get(deviceId);
            gatt.disconnect();
            return;
        }

        bleHandler.postDelayed(() -> resend(deviceId), RETRY_DELAY_MILLIS);
    }
}
