package com.haschtl.Tasker.BLEWriter;

import android.Manifest;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanResult;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import android.util.Log;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.Toast;

import org.json.JSONObject;

import com.twofortyfouram.locale.sdk.client.ui.activity.AbstractAppCompatPluginActivity;
import com.twofortyfouram.spackle.AppBuildInfo;

import net.jcip.annotations.NotThreadSafe;

@NotThreadSafe
public final class EditActivity extends AbstractAppCompatPluginActivity {
    //private final static int REQUEST_ENABLE_BT = 1;
    Bundle CurrentBundle;
    private BluetoothAdapter bluetoothAdapter;
    private BluetoothLeScanner bluetoothLeScanner;
    private boolean isScanning = false;
    private Handler handler = new Handler(Looper.getMainLooper());
    private ArrayAdapter<String> scanListAdapter;
    private AlertDialog scanDialog;
    private static final long SCAN_DURATION_MS = 8000;
    private static final int REQUEST_BT_SCAN = 1001;
    private static final int REQUEST_LOCATION = 1002;
    private Button scanButton;
    private View standaloneContainer;

    @Override
    protected void onCreate(final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.main);

        final BluetoothManager bluetoothManager = (BluetoothManager) getSystemService(BLUETOOTH_SERVICE);
        bluetoothAdapter = bluetoothManager != null ? bluetoothManager.getAdapter() : null;

        scanButton = findViewById(R.id.BLE_Scan_Button);
        scanButton.setOnClickListener(v -> startScan());
        standaloneContainer = findViewById(R.id.BLE_Standalone_Container);
        Button openTaskerButton = findViewById(R.id.BLE_Open_Tasker_Button);
        openTaskerButton.setOnClickListener(v -> openTaskerOrShowHint());
        ((Button) findViewById(R.id.BLE_Save_Button)).setOnClickListener(v -> {
            mIsCancelled = false;
            finish();
        });
        ((Button) findViewById(R.id.BLE_Cancel_Button)).setOnClickListener(v -> {
            mIsCancelled = true;
            finish();
        });

        // Load previous bundle from host if provided.
        Bundle previousBundle = getIntent().getBundleExtra("com.twofortyfouram.locale.intent.extra.BUNDLE");
        String previousBlurb = getIntent().getStringExtra("com.twofortyfouram.locale.intent.extra.BLURB");
        if (previousBundle != null) {
            JSONObject previousJson = jsonFromBundle(previousBundle);
            if (previousJson != null) {
                onPostCreateWithPreviousResult(previousJson, previousBlurb == null ? "" : previousBlurb);
            }
            requestInitialPermissions();
            if (standaloneContainer != null) standaloneContainer.setVisibility(View.GONE);
        } else {
            if (savedInstanceState != null) {
                restoreFromInstanceState(savedInstanceState);
            }
            if (standaloneContainer != null) standaloneContainer.setVisibility(View.VISIBLE);
        }

        refreshScanButtonState();
    }


    @Override
    public void onPostCreateWithPreviousResult(@NonNull final JSONObject previousBnd, @NonNull final String previousBlurb) {
        BLEBundleManager previousBundle = new BLEBundleManager(bundleFromJson(previousBnd));
        ((EditText) findViewById(R.id.BLE_Device_Address)).setText(previousBundle.getDeviceAddress());
        ((EditText) findViewById(R.id.BLE_Service_Guid)).setText(previousBundle.getServiceGuid());
        ((EditText) findViewById(R.id.BLE_Characteristic_Guid)).setText(previousBundle.getCharacteristicGuid());
        ((EditText) findViewById(R.id.BLE_Value)).setText(previousBundle.getValue());
        ((CheckBox) findViewById(R.id.BLE_Send_As_Text)).setChecked(previousBundle.getSendAsText());
        ((CheckBox) findViewById(R.id.BLE_Wait_For_Response)).setChecked(previousBundle.getWaitForResponse());
        ((CheckBox) findViewById(R.id.BLE_Verbose_Feedback)).setChecked(previousBundle.getVerboseFeedback());
    }



    @Override
    public boolean isJsonValid(@NonNull final JSONObject jsonObject) {
        return jsonObject.has("BLE_Address") && jsonObject.has("BLE_Service_Guid")
                && jsonObject.has("BLE_Characteristic_Guid") && jsonObject.has("BLE_Value");
    }

    @Nullable
    @Override
    public JSONObject getResultJson() {
        try {
            BLEBundleManager bundleInterface = new BLEBundleManager(new Bundle());
            bundleInterface.setDeviceAddress(((EditText) findViewById(R.id.BLE_Device_Address)).getText().toString());
            bundleInterface.setServiceGuid(((EditText) findViewById(R.id.BLE_Service_Guid)).getText().toString());
            bundleInterface.setCharacteristicGuid(((EditText) findViewById(R.id.BLE_Characteristic_Guid)).getText().toString());
            bundleInterface.setValue(((EditText) findViewById(R.id.BLE_Value)).getText().toString());
            bundleInterface.setSendAsText(((CheckBox) findViewById(R.id.BLE_Send_As_Text)).isChecked());
            bundleInterface.setWaitForResponse(((CheckBox) findViewById(R.id.BLE_Wait_For_Response)).isChecked());
            bundleInterface.setVerboseFeedback(((CheckBox) findViewById(R.id.BLE_Verbose_Feedback)).isChecked());
            bundleInterface.toBundle().putLong("com.haschtl.Tasker.BLEWriter.extra.INT_VERSION_CODE", AppBuildInfo.getVersionCode(getApplicationContext()));
            return bundleInterfaceToJson(bundleInterface);
        } catch (Exception ex) {
            return null;
        }
    }

    @NonNull
    @Override
    public String getResultBlurb(@NonNull final JSONObject jsonObject) {
        try {
            BLEBundleManager mgr = new BLEBundleManager(bundleFromJson(jsonObject));
            if (mgr.getValue().isEmpty()) {
                return "Blank";
            }
            if (mgr.getSendAsText())
                return mgr.getValue() + " (text)";
            return mgr.getValue();
        } catch (Exception ex) {
            return "Invalid";
        }
    }

    @Override
    public boolean onCreateOptionsMenu(final Menu menu) {
        getMenuInflater().inflate(R.menu.menu, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(final MenuItem item) {
        if (android.R.id.home == item.getItemId()) {
            finish();
        }
        else if (R.id.menu_discard_changes == item.getItemId()) {
            // Signal to AbstractAppCompatPluginActivity that the user canceled.
            mIsCancelled = true;
            finish();

            return true;
        }

        return super.onOptionsItemSelected(item);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        stopScan(true);
    }

    @Override
    protected void onPause() {
        super.onPause();
        stopScan(true);
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString("STATE_DEVICE", ((EditText) findViewById(R.id.BLE_Device_Address)).getText().toString());
        outState.putString("STATE_SERVICE", ((EditText) findViewById(R.id.BLE_Service_Guid)).getText().toString());
        outState.putString("STATE_CHARACTERISTIC", ((EditText) findViewById(R.id.BLE_Characteristic_Guid)).getText().toString());
        outState.putString("STATE_VALUE", ((EditText) findViewById(R.id.BLE_Value)).getText().toString());
        outState.putBoolean("STATE_TEXT_MODE", ((CheckBox) findViewById(R.id.BLE_Send_As_Text)).isChecked());
        outState.putBoolean("STATE_WAIT_FOR_RESPONSE", ((CheckBox) findViewById(R.id.BLE_Wait_For_Response)).isChecked());
        outState.putBoolean("STATE_VERBOSE_FEEDBACK", ((CheckBox) findViewById(R.id.BLE_Verbose_Feedback)).isChecked());
    }

    private void restoreFromInstanceState(@NonNull Bundle state) {
        ((EditText) findViewById(R.id.BLE_Device_Address)).setText(state.getString("STATE_DEVICE", ""));
        ((EditText) findViewById(R.id.BLE_Service_Guid)).setText(state.getString("STATE_SERVICE", ""));
        ((EditText) findViewById(R.id.BLE_Characteristic_Guid)).setText(state.getString("STATE_CHARACTERISTIC", ""));
        ((EditText) findViewById(R.id.BLE_Value)).setText(state.getString("STATE_VALUE", ""));
        ((CheckBox) findViewById(R.id.BLE_Send_As_Text)).setChecked(state.getBoolean("STATE_TEXT_MODE", false));
        ((CheckBox) findViewById(R.id.BLE_Wait_For_Response)).setChecked(state.getBoolean("STATE_WAIT_FOR_RESPONSE", true));
        ((CheckBox) findViewById(R.id.BLE_Verbose_Feedback)).setChecked(state.getBoolean("STATE_VERBOSE_FEEDBACK", false));
    }

    private JSONObject bundleInterfaceToJson(BLEBundleManager mgr) throws Exception {
        JSONObject obj = new JSONObject();
        obj.put("BLE_Address", mgr.getDeviceAddress());
        obj.put("BLE_Service_Guid", mgr.getServiceGuid());
        obj.put("BLE_Characteristic_Guid", mgr.getCharacteristicGuid());
        obj.put("BLE_Value", mgr.getValue());
        obj.put("BLE_Send_As_Text", mgr.getSendAsText());
        obj.put("BLE_Wait_For_Response", mgr.getWaitForResponse());
        obj.put("BLE_Verbose_Feedback", mgr.getVerboseFeedback());
        return obj;
    }

    private Bundle bundleFromJson(JSONObject jsonObject) {
        Bundle bundle = new Bundle();
        BLEBundleManager mgr = new BLEBundleManager(bundle);
        mgr.setDeviceAddress(jsonObject.optString("BLE_Address", ""));
        mgr.setServiceGuid(jsonObject.optString("BLE_Service_Guid", ""));
        mgr.setCharacteristicGuid(jsonObject.optString("BLE_Characteristic_Guid", ""));
        mgr.setValue(jsonObject.optString("BLE_Value", ""));
        mgr.setSendAsText(jsonObject.optBoolean("BLE_Send_As_Text", false));
        mgr.setWaitForResponse(jsonObject.optBoolean("BLE_Wait_For_Response", true));
        mgr.setVerboseFeedback(jsonObject.optBoolean("BLE_Verbose_Feedback", false));
        return bundle;
    }

    private JSONObject jsonFromBundle(Bundle bundle) {
        String jsonString = bundle.getString("com.twofortyfouram.locale.intent.extra.STRING_JSON");
        if (jsonString == null) return null;
        try {
            return new JSONObject(jsonString);
        } catch (Exception ex) {
            return null;
        }
    }

    private void requestInitialPermissions() {
        if (!hasLocationPermission()) {
            requestLocationPermission();
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !hasScanPermission()) {
            requestScanPermission();
        }
    }

    private void startScan() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.JELLY_BEAN_MR2) {
            Toast.makeText(this, R.string.ble_error_not_supported, Toast.LENGTH_SHORT).show();
            return;
        }
        if (!hasScanPermission()) {
            Toast.makeText(this, R.string.ble_error_permission_denied, Toast.LENGTH_SHORT).show();
            requestScanPermission();
            return;
        }
        if (!hasLocationPermission()) {
            Toast.makeText(this, R.string.ble_error_location_permission_denied, Toast.LENGTH_SHORT).show();
            requestLocationPermission();
            return;
        }
        if (bluetoothAdapter == null || !bluetoothAdapter.isEnabled()) {
            Toast.makeText(this, R.string.ble_error_bluetooth_unavailable, Toast.LENGTH_SHORT).show();
            return;
        }
        if (isScanning) {
            return;
        }
        isScanning = true;

        bluetoothLeScanner = bluetoothAdapter.getBluetoothLeScanner();
        if (bluetoothLeScanner == null) {
            Toast.makeText(this, R.string.ble_error_bluetooth_unavailable, Toast.LENGTH_SHORT).show();
            isScanning = false;
            return;
        }

        scanListAdapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1);
        scanDialog = new AlertDialog.Builder(this)
                .setTitle(R.string.ble_scan_status_scanning)
                .setAdapter(scanListAdapter, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialogInterface, int which) {
                        String entry = scanListAdapter.getItem(which);
                        if (entry != null && entry.contains("(") && entry.contains(")")) {
                            String address = entry.substring(entry.lastIndexOf('(') + 1, entry.lastIndexOf(')'));
                            ((EditText) findViewById(R.id.BLE_Device_Address)).setText(address);
                        }
                        stopScan(true);
                    }
                })
                .setOnCancelListener(dialog -> stopScan(true))
                .create();
        scanDialog.show();

        bluetoothLeScanner.startScan(scanCallback);
        handler.postDelayed(() -> stopScan(false), SCAN_DURATION_MS);
    }

    private void stopScan(boolean dismissDialog) {
        if (bluetoothLeScanner != null && isScanning) {
            bluetoothLeScanner.stopScan(scanCallback);
        }
        isScanning = false;
        if (scanDialog != null && scanDialog.isShowing()) {
            if (dismissDialog) {
                scanDialog.dismiss();
            } else {
                scanDialog.setTitle(getString(R.string.ble_scan_status_finished));
            }
        }
    }

    private final ScanCallback scanCallback = new ScanCallback() {
        @Override
        public void onScanResult(int callbackType, ScanResult result) {
            runOnUiThread(() -> addDeviceToList(result.getDevice()));
        }

        @Override
        public void onBatchScanResults(java.util.List<ScanResult> results) {
            runOnUiThread(() -> {
                for (ScanResult r : results) {
                    addDeviceToList(r.getDevice());
                }
            });
        }

        @Override
        public void onScanFailed(int errorCode) {
            runOnUiThread(() -> {
                Toast.makeText(EditActivity.this, getString(R.string.ble_error_scan_failed, errorCode), Toast.LENGTH_SHORT).show();
                stopScan(false);
            });
        }
    };

    private void addDeviceToList(BluetoothDevice device) {
        if (scanListAdapter == null || device == null || device.getAddress() == null) {
            return;
        }
        for (int i = 0; i < scanListAdapter.getCount(); i++) {
            if (scanListAdapter.getItem(i) != null && scanListAdapter.getItem(i).contains(device.getAddress())) {
                return;
            }
        }
        String label = (device.getName() == null || device.getName().isEmpty()) ?
                getString(R.string.ble_scan_unknown) : device.getName();
        scanListAdapter.add(label + " (" + device.getAddress() + ")");
        scanListAdapter.notifyDataSetChanged();
    }

    private boolean hasScanPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return true;
        }
        return ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_SCAN) == android.content.pm.PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    private void requestScanPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            String[] perms = new String[]{Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT};
            if (ActivityCompat.shouldShowRequestPermissionRationale(this, Manifest.permission.BLUETOOTH_SCAN)) {
                showPermissionRationale(R.string.ble_permission_rationale_scan, perms, REQUEST_BT_SCAN);
            } else {
                ActivityCompat.requestPermissions(this, perms, REQUEST_BT_SCAN);
            }
        }
    }

    private boolean hasLocationPermission() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    private void requestLocationPermission() {
        String[] perms = new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION};
        if (ActivityCompat.shouldShowRequestPermissionRationale(this, Manifest.permission.ACCESS_FINE_LOCATION)) {
            showPermissionRationale(R.string.ble_permission_rationale_location, perms, REQUEST_LOCATION);
        } else {
            ActivityCompat.requestPermissions(this, perms, REQUEST_LOCATION);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_BT_SCAN) {
            if (hasScanPermission()) {
                startScan();
            } else {
                Toast.makeText(this, R.string.ble_error_permission_denied, Toast.LENGTH_SHORT).show();
            }
        } else if (requestCode == REQUEST_LOCATION) {
            if (hasLocationPermission()) {
                startScan();
            } else {
                Toast.makeText(this, R.string.ble_error_location_permission_denied, Toast.LENGTH_SHORT).show();
            }
        }
        refreshScanButtonState();
    }

    private void showPermissionRationale(int messageId, String[] permissions, int requestCode) {
        new AlertDialog.Builder(this)
                .setTitle(R.string.ble_permission_title)
                .setMessage(messageId)
                .setPositiveButton(android.R.string.ok, (dialog, which) ->
                        ActivityCompat.requestPermissions(EditActivity.this, permissions, requestCode))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void refreshScanButtonState() {
        boolean enabled = hasScanPermission() && hasLocationPermission();
        if (scanButton != null) {
            scanButton.setEnabled(enabled);
            scanButton.setText(enabled ? R.string.ble_Scan_Button : R.string.ble_scan_button_permission_needed);
        }
    }

    private void openTaskerOrShowHint() {
        try {
            Intent launchIntent = getPackageManager().getLaunchIntentForPackage("net.dinglisch.android.taskerm");
            if (launchIntent != null) {
                startActivity(launchIntent);
            } else {
                Toast.makeText(this, R.string.ble_open_tasker_not_found, Toast.LENGTH_SHORT).show();
            }
        } catch (Exception ex) {
            Toast.makeText(this, R.string.ble_open_tasker_not_found, Toast.LENGTH_SHORT).show();
        }
    }
}
