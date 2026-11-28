package com.haschtl.Tasker.BLEWriter;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import androidx.annotation.RequiresApi;
import android.util.Log;
import android.widget.Toast;
import java.nio.charset.Charset;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Semaphore;

@RequiresApi(api = Build.VERSION_CODES.JELLY_BEAN_MR2)
public class BundleExecutor extends BluetoothGattCallback {

    private BLEBundleManager currentBLEBundleManager;
    private Queue<BLEBundleManager> todo = new ConcurrentLinkedQueue<>();
    private BluetoothGatt gattDevice;
    private BluetoothAdapter bluetoothAdapter;
    private Context appContext;
    private static Semaphore activeConversationLock = new Semaphore(1);
    static BundleExecutor executor;

    // BluetoothGattCallback methods fire on whatever thread the BLE stack
    // happens to call back on (not guaranteed to be the main thread, unlike
    // FireReceiver's own direct Toast.makeText() calls) - Toast requires a
    // prepared Looper, so route through the main thread explicitly here
    // instead of assuming one's already current.
    private void postToast(String message) {
        if (appContext == null) return;
        new Handler(Looper.getMainLooper()).post(() ->
                Toast.makeText(appContext, message, Toast.LENGTH_LONG).show());
    }

    // Only the codes actually worth distinguishing for debugging a failed
    // write against this kind of custom GATT server - anything else just
    // shows the raw numeric status, which is still far more than nothing.
    private static String gattStatusName(int status) {
        switch (status) {
            case BluetoothGatt.GATT_SUCCESS: return "SUCCESS";
            case 2: return "READ_NOT_PERMITTED";
            case 3: return "WRITE_NOT_PERMITTED";
            case 5: return "INSUFFICIENT_AUTHENTICATION";
            case 6: return "REQUEST_NOT_SUPPORTED";
            case 7: return "INVALID_OFFSET";
            case 8: return "INSUFFICIENT_AUTHORIZATION";
            case 13: return "INVALID_ATTRIBUTE_LENGTH";
            case 15: return "INSUFFICIENT_ENCRYPTION";
            case 133: return "GATT_ERROR (often: wrong service/characteristic, or link not actually ready yet)";
            case 137: return "CONNECTION_CONGESTED";
            case BluetoothGatt.GATT_FAILURE: return "GATT_FAILURE";
            default: return "UNKNOWN";
        }
    }

    private static byte[] hexStringToByteArray(String s) {
        int len = s.length();
        byte[] data = new byte[len / 2];
        for (int i = 0; i < len; i += 2) {
            data[i / 2] = (byte) ((Character.digit(s.charAt(i), 16) << 4)
                    + Character.digit(s.charAt(i+1), 16));
        }
        return data;
    }

    private static byte[] toPayload(BLEBundleManager BLEBundleManager) {
        if (BLEBundleManager.getSendAsText()) {
            return BLEBundleManager.getValue().getBytes(Charset.forName("UTF-8"));
        }

        String sanitizedHex = BLEBundleManager.getValue().replaceAll("\\s", "");
        if ((sanitizedHex.length() % 2) != 0) {
            Log.w("BLEED", "Odd number of hex characters supplied; trimming the last nibble");
            sanitizedHex = sanitizedHex.substring(0, sanitizedHex.length() - 1);
        }

        return hexStringToByteArray(sanitizedHex);
    }

    private BundleExecutor(Context context, Bundle bundle){
        currentBLEBundleManager = new BLEBundleManager(bundle);
        appContext = context.getApplicationContext();
        BluetoothManager manager = (BluetoothManager) context.getSystemService(Context.BLUETOOTH_SERVICE);
        bluetoothAdapter = manager != null ? manager.getAdapter() : BluetoothAdapter.getDefaultAdapter();
        BluetoothDevice device = bluetoothAdapter != null ? bluetoothAdapter.getRemoteDevice(currentBLEBundleManager.getDeviceAddress()) : null;
        if (device != null) {
            gattDevice =  device.connectGatt(context, true, this);
        }
        executor = this;
    }

    private boolean isCurrentDeviceKnownToBtSubsystem(BluetoothManager manager){
        if (gattDevice == null)
            return false;
        if (manager == null)
            return false;
        for (BluetoothDevice device : manager.getConnectedDevices(BluetoothProfile.GATT))
            if (gattDevice.getDevice().getAddress().equals(device.getAddress()))
                return true;
        return false;
    }

    static void Execute(Context context, Bundle bundle){
        BLEBundleManager BLEBundleManager = new BLEBundleManager(bundle);
        try {
            if (executor==null) {
                activeConversationLock.acquire();
                executor = new BundleExecutor(context, bundle);
                return;
            }
            executor.todo.add(BLEBundleManager);


            if (!activeConversationLock.tryAcquire())
                //connection exists, bundle queued at #"+ executor.todo.size()
                return;
            try {
                //using cached device connection: executor.gattDevice
                if (executor.isCurrentDeviceKnownToBtSubsystem((BluetoothManager) context.getSystemService(Context.BLUETOOTH_SERVICE)))
                    executor.Play(executor.todo.remove(), executor.gattDevice);
            }catch (Exception ex)
            {
                //Current connection is assumed dead, rebuilding...
                executor = new BundleExecutor(context, bundle);
            }
        } catch (Exception ex)
        {
            Log.e("BLEED", "FireReceiver.BundleExecutor.Execute Died", ex);
        }
    }

    @Override
    public void onConnectionStateChange(BluetoothGatt gatt, int status, int newState) {
        try {
            super.onConnectionStateChange(gatt, status, newState);

            if (executor==null)
                //no executor!, bailing
                return;

            if (status == BluetoothGatt.GATT_SUCCESS && newState == BluetoothGatt.STATE_CONNECTED)
                if (gatt.getServices().size() == 0)
                    gatt.discoverServices();
                else
                    Play(currentBLEBundleManager, gatt);
            else if (newState == BluetoothGatt.STATE_DISCONNECTED || status == BluetoothGatt.GATT_FAILURE) {
                // status != GATT_SUCCESS here means the link actually went
                // wrong (e.g. encryption/bonding failed) rather than a plain
                // disconnect once work was done - the exact case that was
                // previously invisible without adb logcat.
                if (status != BluetoothGatt.GATT_SUCCESS && currentBLEBundleManager != null
                        && currentBLEBundleManager.getVerboseFeedback()) {
                    postToast(appContext.getString(R.string.ble_debug_connection_dropped, status, gattStatusName(status)));
                }
                activeConversationLock.release();
                gatt.close();
                executor = null;
            }
        }catch (Exception ex){
            Log.d("BLEED", "FireReceiver.firePluginSetting.onConnectionStateChange is off script, dropping connection",ex);
            activeConversationLock.release();
            if (!(gattDevice == null))
                if (newState != BluetoothGatt.STATE_DISCONNECTED)
                    gattDevice.disconnect();
        }
    }

    @RequiresApi(api = Build.VERSION_CODES.KITKAT)
    @Override
    public void onServicesDiscovered(BluetoothGatt gatt, int status) {
        try{
            gattDevice = gatt;
            if (status == BluetoothGatt.GATT_SUCCESS)
                Play(currentBLEBundleManager, gatt);
        }catch (Exception ex){
            Log.d("BLEED", "FireReceiver.firePluginSetting.onServicesDiscovered is off script, dropping connection", ex);
            activeConversationLock.release();
            if (!(gattDevice == null))
                gattDevice.disconnect();
        }
    }


    @Override
    public void onCharacteristicWrite(BluetoothGatt gatt, BluetoothGattCharacteristic characteristic, int status)
    {
        try {
            gattDevice = gatt;
            boolean verbose = currentBLEBundleManager != null && currentBLEBundleManager.getVerboseFeedback();
            if (status != BluetoothGatt.GATT_SUCCESS){
                if (verbose) {
                    postToast(appContext.getString(R.string.ble_debug_write_failed, status, gattStatusName(status)));
                }
                //write failed, retrying
                Play(currentBLEBundleManager, gattDevice);
                return;
            }
            if (verbose) {
                postToast(appContext.getString(R.string.ble_debug_write_ok, characteristic.getUuid().toString()));
            }
            //write successful
            if (!todo.isEmpty()) {
                Play(todo.remove(), gattDevice);
            } else {
                // nothing more to do, releasing activeConversationLock
                activeConversationLock.release();
            }
        }catch (Exception ex){
            Log.d("BLEED", "FireReceiver.firePluginSetting.onCharacteristicWrite is off script, dropping connection", ex);
            activeConversationLock.release();
            if (!(gattDevice == null))
                gattDevice.disconnect();

        }
    }

    private static BluetoothGattCharacteristic BuildCharacteristic(BLEBundleManager BLEBundleManager, BluetoothGatt gattService) {
        BluetoothGattCharacteristic bluetoothGattCharacteristic = BLEBundleManager.getBluetoothGattCharacteristic(gattService);
        if (bluetoothGattCharacteristic == null) {
            throw new IllegalStateException("Service or characteristic not found on device");
        }
        bluetoothGattCharacteristic.setWriteType(BLEBundleManager.getWaitForResponse()
                ? BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                : BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE);
        return bluetoothGattCharacteristic;
    }

    private void Play(BLEBundleManager BLEBundleManager, BluetoothGatt gattService) {
        try{
            currentBLEBundleManager = BLEBundleManager;
            int i = 0;
            BluetoothGattCharacteristic characteristic = BuildCharacteristic(BLEBundleManager, gattService);
            byte[] payload = toPayload(BLEBundleManager);
            boolean accepted = false;
            while (!accepted && (i < 4)) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    int status = gattService.writeCharacteristic(characteristic, payload, characteristic.getWriteType());
                    accepted = status == BluetoothGatt.GATT_SUCCESS;
                } else {
                    characteristic.setValue(payload);
                    accepted = gattService.writeCharacteristic(characteristic);
                }
                if (!accepted) {
                    i = i + 1;
                    Thread.sleep(250);
                }
            }
            if (!accepted) {
                Log.e("BLEWriter", "Write not accepted after retries for " + BLEBundleManager.getCharacteristicGuid());
            }
        }catch (Exception ex){
            Log.e("BLEWriter", "Write failed", ex);
            activeConversationLock.release();
            if (!(gattDevice == null))
                gattDevice.disconnect();
        }
    }
}
