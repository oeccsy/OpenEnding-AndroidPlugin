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
import android.bluetooth.BluetoothStatusCodes;
import android.bluetooth.le.AdvertiseCallback;
import android.bluetooth.le.AdvertiseData;
import android.bluetooth.le.AdvertiseSettings;
import android.bluetooth.le.BluetoothLeAdvertiser;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelUuid;
import android.util.Log;

import java.util.List;


public class Peripheral {

    private static final String TAG = "OpenEnding";
    private static final long ADVERTISE_TIMEOUT_MILLIS = 30 * 1000;
    private static final int DEFAULT_MTU = 23;
    private static final long RETRY_DELAY_MILLIS = 500;

    private static Peripheral instance;

    private BluetoothManager bluetoothManager;
    private BluetoothAdapter bluetoothAdapter;
    private final Handler bleHandler = new Handler(Looper.getMainLooper());
    // 같은 객체여야 removeCallbacks로 예약한 타이머를 취소할 수 있다
    private final Runnable advertiseTimeoutTask = this::handleAdvertiseTimeout;

    private BluetoothGattServer bluetoothGattServer;
    private BluetoothDevice centralDevice;
    private int mtu = DEFAULT_MTU;
    private final SendQueue sendQueue = new SendQueue();
    private final PacketSplitter packetSplitter = new PacketSplitter();
    private final PacketMerger packetMerger = new PacketMerger();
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
        releaseBluetoothSystem();

        bluetoothManager = (BluetoothManager) UnityContext.getContext().getSystemService(BLUETOOTH_SERVICE);
        bluetoothAdapter = bluetoothManager.getAdapter();

        Log.i(TAG, "Init BluetoothLE System");
    }

    public void requestReleaseBluetoothSystem() {
        bleHandler.post(this::releaseBluetoothSystem);
    }

    private void releaseBluetoothSystem() {
        bleHandler.removeCallbacks(advertiseTimeoutTask);
        if (bluetoothAdapter != null) stopAdvertising();

        if (bluetoothGattServer != null && centralDevice != null) bluetoothGattServer.cancelConnection(centralDevice);
        stopGattServer();

        centralDevice = null;
        sendQueue.clear();
        packetMerger.clear();
        mtu = DEFAULT_MTU;

        Log.i(TAG, "Release BluetoothLE System");
    }

    public void requestStartAdvertising(int deviceId) {
        bleHandler.post(() -> startAdvertising(deviceId));
    }

    private void startAdvertising(int deviceId) {
        if (!bluetoothAdapter.isEnabled()) return;

        BluetoothLeAdvertiser advertiser = bluetoothAdapter.getBluetoothLeAdvertiser();

        AdvertiseSettings advertiseSettings = new AdvertiseSettings.Builder()
                .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
                .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_LOW)
                .setConnectable(true)
                .setTimeout(0)
                .build();

        AdvertiseData advertiseData = new AdvertiseData.Builder()
                .setIncludeDeviceName(false)
                .setIncludeTxPowerLevel(false)
                .addServiceUuid(new ParcelUuid(GameProfile.GAME_SERVICE))
                .build();

        // 광고는 31바이트 한도라 내 ID는 스캔 응답에 싣는다
        AdvertiseData scanResponse = new AdvertiseData.Builder()
                .setIncludeDeviceName(false)
                .addServiceData(new ParcelUuid(GameProfile.GAME_SERVICE), new byte[] {(byte) deviceId})
                .build();

        bleHandler.removeCallbacks(advertiseTimeoutTask);
        bleHandler.postDelayed(advertiseTimeoutTask, ADVERTISE_TIMEOUT_MILLIS);

        advertiser.startAdvertising(advertiseSettings, advertiseData, scanResponse, advertiseCallback);

        Log.i(TAG, "Peripheral Start Advertise");
    }

    public void requestStopAdvertising() {
        bleHandler.post(this::stopAdvertising);
    }

    private void stopAdvertising() {
        // 어떤 경로로 멈추든 시간 초과 예약도 같이 취소한다
        bleHandler.removeCallbacks(advertiseTimeoutTask);

        BluetoothLeAdvertiser advertiser = bluetoothAdapter.getBluetoothLeAdvertiser();
        if (advertiser == null) return;
        advertiser.stopAdvertising(advertiseCallback);

        Log.i(TAG, "Peripheral Stop Advertise");
    }

    private void handleAdvertiseTimeout() {
        stopAdvertising();
        listener.onAdvertiseTimeout();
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
            // 실패 뒤에 시간 초과 알림이 또 가지 않게 예약을 취소한다
            bleHandler.removeCallbacks(advertiseTimeoutTask);
            listener.onAdvertiseFailed(errorCode);

            Log.i(TAG, "Peripheral Start Fail : " + errorCode);
        }
    };

    public void requestStartGattServer() {
        bleHandler.post(this::startGattServer);
    }

    private void startGattServer() {
        stopGattServer();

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
        if (bluetoothGattServer == null) return;

        bluetoothGattServer.close();
        bluetoothGattServer = null;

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

            bleHandler.post(() -> handleReceivedData(value));

            // 응답은 큐를 거치지 않고 바로 보낸다
            bluetoothGattServer.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, null);
        }

        @Override
        public void onDescriptorReadRequest(BluetoothDevice device, int requestId, int offset, BluetoothGattDescriptor descriptor) {
            super.onDescriptorReadRequest(device, requestId, offset, descriptor);
            bluetoothGattServer.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, null);
        }

        @Override
        public void onMtuChanged(BluetoothDevice device, int mtu) {
            super.onMtuChanged(device, mtu);
            bleHandler.post(() -> handleMtuChanged(mtu));
        }

        @Override
        public void onNotificationSent(BluetoothDevice device, int status) {
            super.onNotificationSent(device, status);
            if (status != BluetoothGatt.GATT_SUCCESS) Log.i(TAG, "Indicate 실패 : " + status);

            bleHandler.post(() -> handleNotificationSent(status));
        }

        @Override
        public void onDescriptorWriteRequest(BluetoothDevice device, int requestId, BluetoothGattDescriptor descriptor, boolean preparedWrite, boolean responseNeeded, int offset, byte[] value) {
            super.onDescriptorWriteRequest(device, requestId, descriptor, preparedWrite, responseNeeded, offset, value);
            bluetoothGattServer.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, null);
        }
    };

    // 서버 콜백은 바인더 스레드라 bleHandler에서 처리한다
    private void handleConnectionStateChange(BluetoothDevice device, int status, int newState) {
        if (status != BluetoothGatt.GATT_SUCCESS) {
            centralDevice = null;
            sendQueue.clear();
            packetMerger.clear();
            mtu = DEFAULT_MTU;
            listener.onDeviceDisconnected(BleEventListener.HOST_DEVICE_ID, status);

            Log.i(TAG, "GATT Failure, status : " + status);
            return;
        }

        switch (newState) {
            case BluetoothProfile.STATE_CONNECTED :
                centralDevice = device;
                stopAdvertising();
                sendQueue.clear();
                packetMerger.clear();
                mtu = DEFAULT_MTU;
                listener.onDeviceConnected(BleEventListener.HOST_DEVICE_ID);

                Log.i(TAG, "Connect : " + device.getAddress());
                break;
            case BluetoothProfile.STATE_DISCONNECTED :
                centralDevice = null;
                sendQueue.clear();
                packetMerger.clear();
                mtu = DEFAULT_MTU;
                listener.onDeviceDisconnected(BleEventListener.HOST_DEVICE_ID, status);

                Log.i(TAG, "Disconnect : " + device.getAddress());
                break;
        }
    }

    private void handleMtuChanged(int mtu) {
        this.mtu = mtu;
        Log.i(TAG, "MTU 변경 : " + mtu);
    }

    private void handleReceivedData(byte[] value) {
        byte[] data = packetMerger.add(value);
        if (data == null) return;

        listener.onDataReceived(BleEventListener.HOST_DEVICE_ID, data);
    }

    public void requestIndicate(byte[] data) {
        bleHandler.post(() -> indicate(data));
    }

    // Peripheral -> Central 송신
    private void indicate(byte[] data) {
        if (centralDevice == null) {
            Log.i(TAG, "Indicate 건너뜀, 연결된 Central 없음");
            return;
        }

        List<byte[]> packets = packetSplitter.split(data, mtu);
        if (packets.isEmpty()) {
            Log.i(TAG, "Indicate 건너뜀, 데이터가 너무 큼 : " + data.length);
            return;
        }

        for (byte[] packet : packets) {
            sendQueue.add(packet);
        }
        if (!sendQueue.isSending()) sendNext();
    }

    private void handleNotificationSent(int status) {
        if (status != BluetoothGatt.GATT_SUCCESS) {
            handleSendFailure();
            return;
        }

        if (sendQueue.getFailCount() > 0) listener.onSendRecovered(BleEventListener.HOST_DEVICE_ID);
        sendNext();
    }

    private void sendNext() {
        byte[] data = sendQueue.poll();
        if (data == null) return;

        sendPacket(data);
    }

    // 실패한 조각을 그 자리에서 다시 보낸다. 뒤 조각은 기다리므로 순서가 지켜진다
    private void resend() {
        byte[] data = sendQueue.getCurrent();
        if (data == null) return;

        sendPacket(data);
    }

    private void sendPacket(byte[] data) {
        BluetoothDevice device = centralDevice;
        BluetoothGattCharacteristic characteristic = bluetoothGattServer.getService(GameProfile.GAME_SERVICE).getCharacteristic(GameProfile.CHARACTERISTIC_GAME_DATA);

        // 13(API 33)부터 값을 인자로 넘기는 API로 바뀌었다
        boolean isRequested;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            int status = bluetoothGattServer.notifyCharacteristicChanged(device, characteristic, true, data);
            isRequested = status == BluetoothStatusCodes.SUCCESS;
        } else {
            characteristic.setValue(data);
            isRequested = bluetoothGattServer.notifyCharacteristicChanged(device, characteristic, true);
        }

        if (!isRequested) {
            Log.i(TAG, "Indicate 거절됨");
            handleSendFailure();
            return;
        }

        Log.i(TAG, "Indicate");
    }

    // 재시도 횟수를 넘으면 연결을 끊는다. 이후는 끊김 → 재접속 흐름이 맡는다
    private void handleSendFailure() {
        boolean canRetry = sendQueue.tryRetry();
        listener.onSendFailed(BleEventListener.HOST_DEVICE_ID, sendQueue.getFailCount());
        Log.i(TAG, "Indicate 실패 횟수 : " + sendQueue.getFailCount());

        if (!canRetry) {
            if (centralDevice != null) bluetoothGattServer.cancelConnection(centralDevice);
            return;
        }

        bleHandler.postDelayed(this::resend, RETRY_DELAY_MILLIS);
    }
}