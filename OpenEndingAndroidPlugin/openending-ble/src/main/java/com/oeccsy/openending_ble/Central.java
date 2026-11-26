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

public class Central {

    private static final String TAG = "OpenEnding";
    private static final long SCAN_TIMEOUT_MILLIS = 2 * 60 * 1000;

    private static Central instance;

    private BluetoothManager bluetoothManager;
    private BluetoothAdapter bluetoothAdapter;
    // Unity 요청과 BLE 콜백이 모두 이 큐를 거쳐 안드로이드 메인 스레드에서 차례로 실행된다
    private final Handler bleHandler = new Handler(Looper.getMainLooper());

    private ArrayList<BluetoothDevice> scanResults = new ArrayList<BluetoothDevice>();
    private HashMap<String, BluetoothGatt> connectedGATT = new HashMap();
    private BleEventListener listener;

    public static Central getInstance() {
        if (instance == null) {
            instance = new Central();
        }
        return instance;
    }

    // C#이 이벤트를 받으려고 등록한다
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
            // 콜백을 bleHandler 스레드에서 받고, Classic이 아닌 LE로만 연결한다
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

        @Override
        public void onMtuChanged(BluetoothGatt gatt, int mtu, int status) {
            super.onMtuChanged(gatt, mtu, status);

            switch(status) {
                case BluetoothGatt.GATT_SUCCESS:
                    Log.i(TAG, "mtu 변경 성공 : " + mtu);
                    break;
                default:
                    Log.i(TAG, "mtu 변경 실패 : " + mtu);
                    break;
            }
        }

        @Override
        public void onConnectionStateChange(BluetoothGatt gatt, int status, int newState) {
            super.onConnectionStateChange(gatt, status, newState);
            
            if (status != BluetoothGatt.GATT_SUCCESS) {
                gatt.close();
                connectedGATT.remove(gatt.getDevice().getName());
                listener.onDeviceDisconnected(gatt.getDevice().getName(), status);

                Log.i(TAG, "GATT Failure, status : " + status);
                return;
            }

            switch(newState) {
                case BluetoothProfile.STATE_CONNECTED :
                    gatt.discoverServices();
                    connectedGATT.put(gatt.getDevice().getName(), gatt);

                    Log.i(TAG, "Connect : " + gatt.getDevice().getName());
                    break;
                case BluetoothProfile.STATE_DISCONNECTED :
                    gatt.close();
                    connectedGATT.remove(gatt.getDevice().getName());
                    listener.onDeviceDisconnected(gatt.getDevice().getName(), status);

                    Log.i(TAG, "Disconnect : " + gatt.getDevice().getName());
                    break;
            }
        }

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
                    // 반쯤 연결된 채로 남지 않게 끊는다. 끊김 콜백에서 정리된다
                    gatt.disconnect();
                    Log.i(TAG, "service 발견 실패 : " + gatt.getDevice().getName());
                    break;
            }
        }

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

            byte[] data = characteristic.getValue();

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

    public void requestChangeMtu(int mtu) {
        bleHandler.post(() -> changeMtu(mtu));
    }

    private void changeMtu(int mtu) {
        if(mtu > 512) mtu = 512;

        for(BluetoothGatt gatt : connectedGATT.values()) {
            gatt.requestMtu(mtu);
        }

        Log.i(TAG, "Try Set MTU : " + mtu);
    }

    public void requestWrite(String deviceName, byte[] data) {
        bleHandler.post(() -> write(deviceName, data));
    }

    // Central -> Peripheral 송신
    private void write(String deviceName, byte[] data) {
        BluetoothGatt gatt = connectedGATT.get(deviceName);
        // 막 끊긴 기기로 보내려는 경우. Unity는 끊김 이벤트로 이미 알고 있다
        if (gatt == null) {
            Log.i(TAG, "Write 건너뜀, 연결되지 않은 기기 : " + deviceName);
            return;
        }

        BluetoothGattService service = gatt.getService(GameProfile.GAME_SERVICE);
        BluetoothGattCharacteristic characteristic = service.getCharacteristic(GameProfile.CHARACTERISTIC_GAME_DATA);

        characteristic.setValue(data);
        characteristic.setWriteType(BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT);

        // 이전 쓰기가 끝나기 전이면 false가 나오고 데이터가 버려진다. 송신 큐(A2)에서 해결한다
        boolean isRequested = gatt.writeCharacteristic(characteristic);
        if (!isRequested) Log.i(TAG, "Write 거절됨 : " + deviceName);
    }
}
