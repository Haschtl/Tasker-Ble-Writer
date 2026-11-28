package com.haschtl.Tasker.BLEWriter;

import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCharacteristic;
import android.os.Build;
import android.os.Bundle;
import androidx.annotation.RequiresApi;

import java.util.UUID;

/*
 * This class manages storage and retrieval of values from the bundle, in a strongly referenced manner
 */

class BLEBundleManager {
    private Bundle bundle;

    BLEBundleManager(Bundle bundle){
        this.bundle = bundle;
    }

    String getDeviceAddress() { return bundle.getString("BLE_Address", ""); }
    void setDeviceAddress(String address){ bundle.putString("BLE_Address", address); }

    String getServiceGuid() { return bundle.getString("BLE_Service_Guid", ""); }
    void setServiceGuid(String address){ bundle.putString("BLE_Service_Guid", address); }

    String getCharacteristicGuid() { return bundle.getString("BLE_Characteristic_Guid", ""); }
    void setCharacteristicGuid(String address){ bundle.putString("BLE_Characteristic_Guid", address); }

    String getValue(){ return bundle.getString("BLE_Value", "");}
    void setValue(String value){ bundle.putString("BLE_Value", value);}

    boolean getSendAsText(){ return bundle.getBoolean("BLE_Send_As_Text", false); }
    void setSendAsText(boolean sendAsText){ bundle.putBoolean("BLE_Send_As_Text", sendAsText); }

    // true (default) = WRITE_TYPE_DEFAULT (waits for the peripheral's ATT-level
    // ack before the next queued write fires) - the only behavior this plugin
    // had before this option existed, so the default preserves it exactly.
    // false = WRITE_TYPE_NO_RESPONSE ("fire and forget" Write Command, no ack
    // at all) - some peripherals only expose the no-response property, and
    // forcing WRITE_TYPE_DEFAULT against one of those makes writeCharacteristic()
    // fail outright rather than silently downgrading.
    boolean getWaitForResponse(){ return bundle.getBoolean("BLE_Wait_For_Response", true); }
    void setWaitForResponse(boolean waitForResponse){ bundle.putBoolean("BLE_Wait_For_Response", waitForResponse); }

    // Off by default so normal (non-debugging) use stays exactly as quiet as
    // it always was - only surfaces a Toast with the real GATT status code
    // (BundleExecutor's own retry loop already handles the failure itself;
    // this is purely visibility into what actually happened, not behavior).
    boolean getVerboseFeedback(){ return bundle.getBoolean("BLE_Verbose_Feedback", false); }
    void setVerboseFeedback(boolean verboseFeedback){ bundle.putBoolean("BLE_Verbose_Feedback", verboseFeedback); }

    Bundle toBundle() {
        return bundle;
    }

    @RequiresApi(api = Build.VERSION_CODES.JELLY_BEAN_MR2)
    BluetoothGattCharacteristic getBluetoothGattCharacteristic(BluetoothGatt gattService) {
        if (gattService == null) {
            return null;
        }
        UUID serviceId = UUID.fromString(getServiceGuid());
        UUID charId = UUID.fromString(getCharacteristicGuid());
        if (gattService.getService(serviceId) == null) {
            return null;
        }
        return gattService.getService(serviceId).getCharacteristic(charId);
    }

}
