package com.pocketide.app.ui.auth;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.Toast;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import com.pocketide.app.data.api.ApiClient;
import com.pocketide.app.data.model.GitHubModels;
import com.pocketide.app.databinding.ActivityLoginBinding;
import com.pocketide.app.ui.home.MainActivity;
import com.pocketide.app.util.TokenStore;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class LoginActivity extends AppCompatActivity {
    private ActivityLoginBinding b;
    private TokenStore tokenStore;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivityLoginBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        tokenStore = new TokenStore(this);

        b.btnGoogle.setVisibility(View.GONE);
        b.tvOr.setVisibility(View.GONE);
        b.btnGithub.setText("1. Generate GitHub Token (All Permissions)");
        b.btnPat.setText("2. Paste GitHub Token & Sign In");

        b.btnGithub.setOnClickListener(v -> {
            String url = "https://github.com/settings/tokens/new?scopes=repo,workflow,delete_repo,read:user&description=PocketIDE_App";
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        });

        b.btnPat.setOnClickListener(v -> showPatDialog());
    }

    private void showPatDialog() {
        EditText et = new EditText(this);
        et.setHint("ghp_xxxxxxxxxxxxxxxxxxxx");
        et.setPadding(48, 32, 48, 32);
        new AlertDialog.Builder(this)
                .setTitle("Sign in with GitHub Token")
                .setMessage("Paste your GitHub Personal Access Token (with repo, workflow, delete_repo scopes).")
                .setView(et)
                .setPositiveButton("Sign In", (d, w) -> {
                    String tok = et.getText().toString().trim();
                    if (tok.isEmpty()) return;
                    verifyAndSaveToken(tok);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void verifyAndSaveToken(String token) {
        tokenStore.saveToken("Developer", token);
        ApiClient.get(this).getMe().enqueue(new Callback<GitHubModels.User>() {
            @Override
            public void onResponse(Call<GitHubModels.User> call, Response<GitHubModels.User> res) {
                if (res.isSuccessful() && res.body() != null) {
                    tokenStore.saveToken(res.body().login, token);
                    startActivity(new Intent(LoginActivity.this, MainActivity.class));
                    finish();
                } else {
                    Toast.makeText(LoginActivity.this, "Invalid GitHub token (" + res.code() + ")", Toast.LENGTH_SHORT).show();
                }
            }
            @Override
            public void onFailure(Call<GitHubModels.User> call, Throwable t) {
                Toast.makeText(LoginActivity.this, "Network error: " + t.getMessage(), Toast.LENGTH_SHORT).show();
            }
        });
    }
}
