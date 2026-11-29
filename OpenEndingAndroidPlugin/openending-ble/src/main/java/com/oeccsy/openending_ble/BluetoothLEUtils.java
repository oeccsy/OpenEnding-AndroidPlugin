package com.oeccsy.openending_ble;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.util.Log;

import java.util.ArrayList;

public class BluetoothLEUtils {

    private static final String TAG = "OpenEnding";
    private static final int REQUEST_PERMISSION_CODE = 1030;

    private static BluetoothLEUtils instance;

    private String[] permissions = new String[] {
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.BLUETOOTH,
            Manifest.permission.BLUETOOTH_ADMIN
    };

    // manifest의 BLUETOOTH_SCAN에 neverForLocation을 붙여서 위치 권한이 필요 없다
    private String[] permissionsApi31 = new String[] {
            Manifest.permission.BLUETOOTH_ADVERTISE,
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_CONNECT
    };

    public static BluetoothLEUtils getInstance() {
        if (instance == null) {
            instance = new BluetoothLEUtils();
        }
        return instance;
    }

    private BluetoothAdapter getAdapter() {
        BluetoothManager bluetoothManager = (BluetoothManager) UnityContext.getContext().getSystemService(Context.BLUETOOTH_SERVICE);
        return bluetoothManager.getAdapter();
    }

    public boolean isBluetoothLEFeatureExist() {
        BluetoothAdapter tempBluetoothLEAdapter = getAdapter();

        if (tempBluetoothLEAdapter != null && UnityContext.getContext().getPackageManager().hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)) {
            Log.i(TAG, "BLE Supported");
            return true;
        }
        else
        {
            Log.i(TAG, "BLE not Supported");
            return false;
        }
    }

    // 안드로이드 12(API 31)부터 블루투스 권한이 바뀌었다
    private String[] getRequiredPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) return permissionsApi31;
        return permissions;
    }

    public boolean hasBluetoothLEPermissions() {
        for (String permission : getRequiredPermissions()) {
            if (UnityContext.getContext().checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
                return false;
            }
        }

        return true;
    }

    public boolean isBluetoothLEEnable() {
        if (getAdapter().isEnabled())
        {
            return true;
        }
        else
        {
            return false;
        }
    }

    public void requestPermissions() {
        UnityContext.getActivity().requestPermissions(getRequiredPermissions(), REQUEST_PERMISSION_CODE);
        Log.i(TAG, "Bluetooth 권한 요청 완료");
    }

//    public void requestEnableBluetoothLE() {
//        Intent enableBluetoothIntent = new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE);
//        UnityContext.getContext().startActivityForResult(enableBluetoothIntent, REQUEST_PERMISSION_CODE);
//        AndroidUtils.toast("permission request done!");
//    }
}