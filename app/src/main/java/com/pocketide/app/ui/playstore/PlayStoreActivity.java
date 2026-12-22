package com.pocketide.app.ui.playstore;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Environment;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import com.pocketide.app.databinding.ActivityPlaystoreBinding;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

public class PlayStoreActivity extends AppCompatActivity {
    private ActivityPlaystoreBinding b;
    private static final String PREF = "pocketide_playstore_keys";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivityPlaystoreBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        b.btnBack.setOnClickListener(v -> finish());

        SharedPreferences sp = getSharedPreferences(PREF, MODE_PRIVATE);
        b.etAppId.setText(sp.getString("app_id", "com.pocketide.app"));
        b.etKeyAlias.setText(sp.getString("alias", "release-key"));
        b.etStorePass.setText(sp.getString("store_pass", ""));
        b.etKeyPass.setText(sp.getString("key_pass", ""));

        b.btnSaveDownloadKeys.setOnClickListener(v -> {
            String appId = b.etAppId.getText().toString().trim();
            String alias = b.etKeyAlias.getText().toString().trim();
            String spass = b.etStorePass.getText().toString().trim();
            String kpass = b.etKeyPass.getText().toString().trim();
            sp.edit().putString("app_id", appId).putString("alias", alias)
                    .putString("store_pass", spass).putString("key_pass", kpass).apply();

            String content = "=== POCKETIDE PLAY STORE KEYSTORE BACKUP ===\n"
                    + "Application ID: " + appId + "\n"
                    + "Key Alias: " + alias + "\n"
                    + "Store Password: " + spass + "\n"
                    + "Key Password: " + kpass + "\n\n"
                    + "Generate .jks command (Termux/PC):\n"
                    + "keytool -genkey -v -keystore release.jks -keyalg RSA -keysize 2048 -validity 10000 -alias " + alias + "\n";
            saveToDownloads("PlayStore_Keys_" + appId + ".txt", content);
        });

        b.btnExportWorkflow.setOnClickListener(v -> {
            String yml = "name: Play Store Release (AAB + APK)\n"
                    + "on: [workflow_dispatch]\n"
                    + "jobs:\n"
                    + "  release:\n"
                    + "    runs-on: ubuntu-latest\n"
                    + "    steps:\n"
                    + "      - uses: actions/checkout@v4\n"
                    + "      - uses: actions/setup-java@v4\n"
                    + "        with:\n"
                    + "          java-version: '17'\n"
                    + "          distribution: 'temurin'\n"
                    + "      - run: chmod +x gradlew && ./gradlew bundleRelease assembleRelease\n"
                    + "      - uses: actions/upload-artifact@v4\n"
                    + "        with:\n"
                    + "          name: playstore-aab-apk\n"
                    + "          path: |\n"
                    + "            app/build/outputs/bundle/release/*.aab\n"
                    + "            app/build/outputs/apk/release/*.apk\n";
            saveToDownloads("release-playstore.yml", yml);
        });
    }

    private void saveToDownloads(String fileName, String text) {
        try {
            File dir = new File(getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "PocketIDE");
            if (!dir.exists()) dir.mkdirs();
            File out = new File(dir, fileName);
            try (FileOutputStream fos = new FileOutputStream(out)) {
                fos.write(text.getBytes(StandardCharsets.UTF_8));
            }
            Toast.makeText(this, "Saved: " + out.getAbsolutePath(), Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, "Save failed: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }
}
