package com.pocketide.app.ui.editor;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.graphics.Color;
import android.os.Bundle;
import android.util.Base64;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import com.pocketide.app.R;
import com.pocketide.app.data.api.ApiClient;
import com.pocketide.app.data.local.AppDatabase;
import com.pocketide.app.data.local.Entities;
import com.pocketide.app.data.model.GitHubModels;
import com.pocketide.app.databinding.ActivityEditorBinding;
import com.pocketide.app.util.ThemeManager;
import io.github.rosemoe.sora.widget.schemes.EditorColorScheme;
import java.nio.charset.StandardCharsets;
import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class EditorActivity extends AppCompatActivity {
    private ActivityEditorBinding b;
    private String owner, repo, branch, path, sha;
    private float fontSize = 14f;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivityEditorBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());

        owner = getIntent().getStringExtra("owner");
        repo = getIntent().getStringExtra("repo");
        branch = getIntent().getStringExtra("branch");
        path = getIntent().getStringExtra("path");
        sha = getIntent().getStringExtra("sha");

        String name = path != null && path.contains("/") ? path.substring(path.lastIndexOf("/") + 1) : path;
        b.tvFileName.setText(name != null ? name : "scratchpad.java");
        b.tvBreadcrumb.setText((repo != null ? repo + " › " : "Local › ") + (path != null ? path : "scratchpad.java"));
        b.tvBreadcrumb.setBackgroundColor(Color.parseColor("#007ACC"));
        b.tvBreadcrumb.setTextColor(Color.WHITE);
        b.btnBack.setOnClickListener(v -> finish());

        applyVSCodeDarkTheme();
        fontSize = ThemeManager.getEditorFontSize(this);
        b.codeEditor.setTextSize(fontSize);
        b.codeEditor.setWordwrap(ThemeManager.isWordWrap(this));

        setupOneClickControls();
        setupShortcutBar();
        loadFileContent();

        b.btnSave.setOnClickListener(v -> {
            if (owner == null || repo == null) {
                saveLocalDraft();
                Toast.makeText(this, "Saved locally! Open a Repo file to push to GitHub.", Toast.LENGTH_SHORT).show();
            } else {
                showCommitDialog();
            }
        });
    }

    private void applyVSCodeDarkTheme() {
        EditorColorScheme s = new EditorColorScheme();
        s.setColor(EditorColorScheme.WHOLE_BACKGROUND, Color.parseColor("#1E1E1E"));
        s.setColor(EditorColorScheme.LINE_NUMBER_BACKGROUND, Color.parseColor("#1E1E1E"));
        s.setColor(EditorColorScheme.LINE_NUMBER, Color.parseColor("#858585"));
        s.setColor(EditorColorScheme.TEXT_NORMAL, Color.parseColor("#D4D4D4"));
        s.setColor(EditorColorScheme.CURRENT_LINE, Color.parseColor("#2A2D2E"));
        s.setColor(EditorColorScheme.SELECTION_INSERT, Color.parseColor("#007ACC"));
        s.setColor(EditorColorScheme.SELECTION_HANDLE, Color.parseColor("#22D3EE"));
        b.codeEditor.setColorScheme(s);
    }

    private void setupOneClickControls() {
        b.btnSelectAll.setOnClickListener(v -> {
            b.codeEditor.selectAll();
            Toast.makeText(this, "Selected all", Toast.LENGTH_SHORT).show();
        });
        b.btnCopyAll.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("code", b.codeEditor.getText().toString()));
            Toast.makeText(this, "Copied all code!", Toast.LENGTH_SHORT).show();
        });
        b.btnPasteCode.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip() != null && cm.getPrimaryClip().getItemCount() > 0) {
                CharSequence clip = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
                if (clip != null) {
                    b.codeEditor.insertText(clip.toString(), clip.length());
                    b.tvUnsavedDot.setVisibility(View.VISIBLE);
                    Toast.makeText(this, "Pasted!", Toast.LENGTH_SHORT).show();
                }
            }
        });
        b.btnClearAll.setOnClickListener(v -> {
            b.codeEditor.setText("");
            b.tvUnsavedDot.setVisibility(View.VISIBLE);
            Toast.makeText(this, "Cleared all code", Toast.LENGTH_SHORT).show();
        });
        b.btnFontPlus.setOnClickListener(v -> {
            fontSize = Math.min(28f, fontSize + 2f);
            b.codeEditor.setTextSize(fontSize);
            ThemeManager.setEditorFontSize(this, (int) fontSize);
        });
        b.btnFontMinus.setOnClickListener(v -> {
            fontSize = Math.max(10f, fontSize - 2f);
            b.codeEditor.setTextSize(fontSize);
            ThemeManager.setEditorFontSize(this, (int) fontSize);
        });
    }

    private void setupShortcutBar() {
        String[] keys = {"Tab", "{", "}", "(", ")", ";", "\"", "'", "<", ">", "Undo", "Redo"};
        for (String k : keys) {
            Button btn = new Button(this);
            btn.setText(k);
            btn.setAllCaps(false);
            btn.setTextSize(12);
            btn.setTextColor(getColor(R.color.text_primary));
            btn.setBackgroundResource(R.drawable.bg_input);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 92);
            lp.setMarginEnd(8);
            btn.setLayoutParams(lp);
            btn.setOnClickListener(v -> {
                if ("Undo".equals(k)) b.codeEditor.undo();
                else if ("Redo".equals(k)) b.codeEditor.redo();
                else if ("Tab".equals(k)) b.codeEditor.insertText("    ", 4);
                else b.codeEditor.insertText(k, k.length());
                b.tvUnsavedDot.setVisibility(View.VISIBLE);
            });
            b.llShortcuts.addView(btn);
        }
    }

    private void loadFileContent() {
        String key = (owner != null ? owner : "local") + "/" + (repo != null ? repo : "local") + "/" + path;
        Entities.DraftEntity draft = AppDatabase.get(this).dao().getDraft(key);
        if (draft != null && draft.content != null) b.codeEditor.setText(draft.content);
        if (owner == null || repo == null || sha == null || sha.isEmpty()) return;

        ApiClient.get(this).getFileContent(owner, repo, path, branch)
                .enqueue(new Callback<GitHubModels.RepoContent>() {
                    @Override
                    public void onResponse(Call<GitHubModels.RepoContent> call, Response<GitHubModels.RepoContent> res) {
                        if (!isFinishing() && res.isSuccessful() && res.body() != null && res.body().content != null) {
                            sha = res.body().sha;
                            byte[] decoded = Base64.decode(res.body().content.replace("\n", ""), Base64.DEFAULT);
                            b.codeEditor.setText(new String(decoded, StandardCharsets.UTF_8));
                        }
                    }
                    @Override public void onFailure(Call<GitHubModels.RepoContent> call, Throwable t) {}
                });
    }

    private void saveLocalDraft() {
        String key = (owner != null ? owner : "local") + "/" + (repo != null ? repo : "local") + "/" + path;
        AppDatabase.get(this).dao().saveDraft(new Entities.DraftEntity(key, b.codeEditor.getText().toString(), System.currentTimeMillis()));
    }

    @Override protected void onPause() { super.onPause(); saveLocalDraft(); }

    private void showCommitDialog() {
        EditText et = new EditText(this);
        et.setText("Update " + b.tvFileName.getText());
        et.setPadding(48, 32, 48, 32);
        new AlertDialog.Builder(this)
                .setTitle("Commit & Push to " + branch)
                .setView(et)
                .setPositiveButton("Push", (d, w) -> pushChanges(et.getText().toString().trim()))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void pushChanges(String message) {
        String b64 = Base64.encodeToString(b.codeEditor.getText().toString().getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
        ApiClient.get(this).updateFile(owner, repo, path, new GitHubModels.FileUpdateRequest(
                message.isEmpty() ? "Update via PocketIDE" : message, b64,
                (sha == null || sha.isEmpty()) ? null : sha, branch))
                .enqueue(new Callback<ResponseBody>() {
                    @Override
                    public void onResponse(Call<ResponseBody> call, Response<ResponseBody> res) {
                        if (isFinishing()) return;
                        if (res.isSuccessful()) {
                            b.tvUnsavedDot.setVisibility(View.GONE);
                            Toast.makeText(EditorActivity.this, "Pushed to " + branch, Toast.LENGTH_SHORT).show();
                        } else {
                            Toast.makeText(EditorActivity.this, "Push failed: " + res.code(), Toast.LENGTH_SHORT).show();
                        }
                    }
                    @Override public void onFailure(Call<ResponseBody> call, Throwable t) {}
                });
    }
}
