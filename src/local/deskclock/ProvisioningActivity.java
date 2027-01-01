package local.deskclock;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

import java.util.ArrayList;

public final class ProvisioningActivity extends Activity {
    // The setup wizard contract is newer than our Android 9 compile SDK.
    private static final String GET_MODE = "android.app.action.GET_PROVISIONING_MODE";
    private static final String COMPLIANCE = "android.app.action.ADMIN_POLICY_COMPLIANCE";
    private static final String ALLOWED_MODES = "android.app.extra.PROVISIONING_ALLOWED_PROVISIONING_MODES";
    private static final String MODE = "android.app.extra.PROVISIONING_MODE";
    private static final int FULLY_MANAGED = 1;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Intent request = getIntent();
        if (GET_MODE.equals(request.getAction())) {
            ArrayList<Integer> allowed = request.getIntegerArrayListExtra(ALLOWED_MODES);
            if (allowed == null || allowed.contains(FULLY_MANAGED)) {
                setResult(RESULT_OK, new Intent().putExtra(MODE, FULLY_MANAGED));
            }
        } else if (COMPLIANCE.equals(request.getAction()) && ClockAdmin.isOwner(this)) {
            // Choosing the default home and enabling clock schedules are separate, explicit actions.
            setResult(RESULT_OK);
        }
        finish();
    }
}
