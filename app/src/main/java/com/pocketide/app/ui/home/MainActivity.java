package com.pocketide.app.ui.home;

import android.content.Intent;
import android.os.Bundle;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;
import com.pocketide.app.R;
import com.pocketide.app.databinding.ActivityMainBinding;
import com.pocketide.app.ui.actions.ActionsListFragment;
import com.pocketide.app.ui.editor.EditorActivity;
import com.pocketide.app.ui.playstore.PlayStoreActivity;
import com.pocketide.app.ui.profile.ProfileActivity;
import com.pocketide.app.ui.repo.ReposFragment;
import com.pocketide.app.ui.settings.SettingsActivity;
import com.pocketide.app.ui.templates.TemplatesActivity;

public class MainActivity extends AppCompatActivity {
    private ActivityMainBinding b;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());

        if (savedInstanceState == null) {
            loadFragment(new HomeFragment());
        }

        b.bottomNav.setOnItemSelectedListener(item -> {
            int id = item.getItemId();
            if (id == R.id.nav_home) {
                loadFragment(new HomeFragment());
                return true;
            } else if (id == R.id.nav_repos) {
                loadFragment(new ReposFragment());
                return true;
            } else if (id == R.id.nav_editor) {
                Intent i = new Intent(this, EditorActivity.class);
                i.putExtra("path", "scratchpad.java");
                startActivity(i);
                return false;
            } else if (id == R.id.nav_actions) {
                loadFragment(new ActionsListFragment());
                return true;
            } else if (id == R.id.nav_more) {
                showMoreMenu();
                return false;
            }
            return false;
        });
    }

    private void showMoreMenu() {
        String[] options = {"Play Store & Keystore Manager", "Profile & GitHub Account", "Templates", "Settings"};
        new AlertDialog.Builder(this)
                .setTitle("PocketIDE Tools")
                .setItems(options, (d, which) -> {
                    if (which == 0) startActivity(new Intent(this, PlayStoreActivity.class));
                    else if (which == 1) startActivity(new Intent(this, ProfileActivity.class));
                    else if (which == 2) startActivity(new Intent(this, TemplatesActivity.class));
                    else if (which == 3) startActivity(new Intent(this, SettingsActivity.class));
                }).show();
    }

    public void loadFragment(Fragment f) {
        getSupportFragmentManager().beginTransaction()
                .replace(R.id.fragmentContainer, f)
                .commitAllowingStateLoss();
    }
}
