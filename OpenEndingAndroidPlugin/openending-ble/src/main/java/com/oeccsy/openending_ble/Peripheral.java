package com.oeccsy.openending_ble;

import static android.content.Context.BLUETOOTH_SERVICE;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattServer;
import android.bluetooth.BluetoothGattServerCallback;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.bluetooth.le.AdvertiseCallback;
import android.bluetooth.le.AdvertiseData;
import android.bluetooth.le.AdvertiseSettings;
import android.bluetooth.le.BluetoothLeAdvertiser;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelUuid;
import android.util.Log;


public class Peripheral {

    private static final String TAG = "OpenEnding";
    private static final long ADVERTISE_TIMEOUT_MILLIS = 30 * 1000;

    private static Peripheral instance;

    private BluetoothManager bluetoothManager;
    private BluetoothAdapter bluetoothAdapter;
    private final Handler bleHandler = new Handler(Looper.getMainLooper());

    private BluetoothGattServer bluetoothGattServer;
    private BluetoothDevice centralDevice;
    private BleEventListener listener;

    public static Peripheral getInstance() {
        if (instance == null) {
            instance = new Peripheral();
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

        Log.i(TAG, "Init BluetoothLE System");
    }

    public void requestStartAdvertising(String deviceName) {
        bleHandler.post(() -> startAdvertising(deviceName));
    }

    private void startAdvertising(String deviceName) {
        if(!bluetoothAdapter.isEnabled()) return;
        bluetoothAdapter.setName(deviceName);

        BluetoothLeAdvertiser advertiser = bluetoothAdapter.getBluetoothLeAdvertiser();

        AdvertiseSettings advertiseSettings = new AdvertiseSettings.Builder()
                .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
                .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_LOW)
                .setConnectable(true)
                .setTimeout(0)
                .build();

        AdvertiseData advertiseData = new AdvertiseData.Builder()
                .setIncludeDeviceName(true)
                .setIncludeTxPowerLevel(false)
                .addServiceUuid(new ParcelUuid(GameProfile.GAME_SERVICE))
                //.addServiceData(new ParcelUuid(GameProfile.GAME_SERVICE), new byte[] {(byte)deviceNum})
                .build();

        bleHandler.postDelayed(this::stopAdvertising, ADVERTISE_TIMEOUT_MILLIS);

        advertiser.startAdvertising(advertiseSettings, advertiseData, advertiseCallback);

        Log.i(TAG, "Peripheral Start Advertise");
    }

    public void requestStopAdvertising() {
        bleHandler.post(this::stopAdvertising);
    }

    private void stopAdvertising() {
        BluetoothLeAdvertiser advertiser = bluetoothAdapter.getBluetoothLeAdvertiser();
        if(advertiser == null) return;
        advertiser.stopAdvertising(advertiseCallback);

        Log.i(TAG, "Peripheral Stop Advertise");
    }

    private AdvertiseCallback advertiseCallback = new AdvertiseCallback() {
        @Override
        public void onStartSuccess(AdvertiseSettings settingsInEffect) {
            super.onStartSuccess(settingsInEffect);
            Log.i(TAG, "Peripheral Start Success");
        }

        @Override
        public void onStartFailure(int errorCode) {
            super.onStartFailure(errorCode);
            listener.onAdvertiseFailed(errorCode);

            Log.i(TAG, "Peripheral Start Fail : " + errorCode);
        }
    };

    public void requestStartGattServer() {
        bleHandler.post(this::startGattServer);
    }

    private void startGattServer() {
        bluetoothGattServer = bluetoothManager.openGattServer(UnityContext.getContext(), gattServerCallback);
        if (bluetoothGattServer == null) {
            Log.i(TAG, "GattServer 열기 실패");
            return;
        }

        bluetoothGattServer.clearServices();
        bluetoothGattServer.addService(GameProfile.getService());

        Log.i(TAG, "Peripheral Start GattServer");
    }

    public void requestStopGattServer() {
        bleHandler.post(this::stopGattServer);
    }

    private void stopGattServer() {
        if(bluetoothGattServer == null) return;

        bluetoothGattServer.close();

        Log.i(TAG, "Peripheral Stop GattServer");
    }

    private BluetoothGattServerCallback gattServerCallback = new BluetoothGattServerCallback() {

        @Override
        public void onConnectionStateChange(BluetoothDevice device, int status, int newState) {
            super.onConnectionStateChange(device, status, newState);
            bleHandler.post(() -> handleConnectionStateChange(device, status, newState));
        }

        @Override
        public void onCharacteristicReadRequest(BluetoothDevice device, int requestId, int offset, BluetoothGattCharacteristic characteristic) {
            Log.i(TAG, "onCharacteristicReadRequest");
            String uuid = characteristic.getUuid().toString();

            bluetoothGattServer.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, null);
        }

        //C->P 수신
        @Override
        public void onCharacteristicWriteRequest(BluetoothDevice device, int requestId, BluetoothGattCharacteristic characteristic, boolean preparedWrite, boolean responseNeeded, int offset, byte[] value) {
            super.onCharacteristicWriteRequest(device, requestId, characteristic, preparedWrite, responseNeeded, offset, value);
            Log.i(TAG, "onCharacteristicWriteRequest");

            bleHandler.post(() -> handleReceivedData(device, characteristic, value));

            // 응답은 큐를 거치지 않고 바로 보낸다. 늦으면 Central의 다음 쓰기가 그만큼 기다린다
            bluetoothGattServer.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, null);
        }

        @Override
        public void onDescriptorReadRequest(BluetoothDevice device, int requestId, int offset, BluetoothGattDescriptor descriptor) {
            super.onDescriptorReadRequest(device, requestId, offset, descriptor);
            bluetoothGattServer.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, null);
        }

        @Override
        public void onDescriptorWriteRequest(BluetoothDevice device, int requestId, BluetoothGattDescriptor descriptor, boolean preparedWrite, boolean responseNeeded, int offset, byte[] value) {
            super.onDescriptorWriteRequest(device, requestId, descriptor, preparedWrite, responseNeeded, offset, value);
            bluetoothGattServer.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, null);
        }
    };

    // 서버 콜백은 바인더 스레드에서 오므로 bleHandler로 넘겨 처리한다
    private void handleConnectionStateChange(BluetoothDevice device, int status, int newState) {
        // 성공(0)이 아니면 모두 실패로 보고 연결을 정리한다
        if (status != BluetoothGatt.GATT_SUCCESS) {
            centralDevice = null;
            listener.onDeviceDisconnected(device.getName(), status);

            Log.i(TAG, "GATT Failure, status : " + status);
            return;
        }

        switch(newState) {
            case BluetoothProfile.STATE_CONNECTED :
                centralDevice = device;
                listener.onDeviceConnected(device.getName());

                Log.i(TAG, "Connect : " + device.getAddress());
                break;
            case BluetoothProfile.STATE_DISCONNECTED :
                centralDevice = null;
                listener.onDeviceDisconnected(device.getName(), status);

                Log.i(TAG, "Disconnect : " + device.getAddress());
                break;
        }
    }

    private void handleReceivedData(BluetoothDevice device, BluetoothGattCharacteristic characteristic, byte[] value) {
        BluetoothGattCharacteristic ownDeviceCharacteristic = GameProfile.getService().getCharacteristic(characteristic.getUuid());
        ownDeviceCharacteristic.setValue(value);

        listener.onDataReceived(device.getName(), value);
    }

    public void requestIndicate(byte[] data) {
        bleHandler.post(() -> indicate(data));
    }

    // Peripheral -> Central 송신
    private void indicate(byte[] data) {
        BluetoothDevice device = centralDevice;
        // 막 끊긴 경우. Unity는 끊김 이벤트로 이미 알고 있다
        if (device == null) {
            Log.i(TAG, "indicate 건너뜀, 연결된 Central 없음");
            return;
        }

        BluetoothGattCharacteristic characteristic = bluetoothGattServer.getService(GameProfile.GAME_SERVICE).getCharacteristic(GameProfile.CHARACTERISTIC_GAME_DATA);
        characteristic.setValue(data);

        // 이전 indicate가 끝나기 전이면 false가 나오고 데이터가 버려진다. 송신 큐(A2)에서 해결한다
        boolean isRequested = bluetoothGattServer.notifyCharacteristicChanged(device, characteristic, true);
        if (!isRequested) Log.i(TAG, "indicate 거절됨");

        Log.i(TAG, "indicate");
    }
}