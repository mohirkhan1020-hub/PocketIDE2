package com.pocketide.app.ui.repo;

import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.util.Base64;
import android.widget.EditText;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import com.pocketide.app.data.api.ApiClient;
import com.pocketide.app.data.model.GitHubModels;
import com.pocketide.app.databinding.ActivityRepoDetailBinding;
import com.pocketide.app.ui.actions.ActionRunDetailActivity;
import com.pocketide.app.ui.editor.EditorActivity;
import com.pocketide.app.ui.issues.IssuesActivity;
import com.pocketide.app.ui.pr.PrListActivity;
import java.io.*;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class RepoDetailActivity extends AppCompatActivity {
    private ActivityRepoDetailBinding b;
    private FileTreeAdapter adapter;
    private String owner, repo, branch, currentPath = "";
    private boolean wipeBeforeZip = false;

    private final ActivityResultLauncher<String[]> filePicker =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri != null) uploadSingleFile(uri);
            });

    private final ActivityResultLauncher<String[]> zipPicker =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri != null) importZipToRepo(uri, wipeBeforeZip);
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivityRepoDetailBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());

        owner = getIntent().getStringExtra("owner");
        repo = getIntent().getStringExtra("repo");
        branch = getIntent().getStringExtra("branch");
        if (branch == null) branch = "main";

        b.tvRepoTitle.setText(repo);
        b.tvBranchChip.setText(branch + " ▾");
        b.btnBack.setOnClickListener(v -> finish());

        // Long press repo title to Delete Repo
        b.tvRepoTitle.setOnLongClickListener(v -> {
            confirmDeleteRepo();
            return true;
        });

        adapter = new FileTreeAdapter(item -> {
            if ("dir".equals(item.type)) {
                currentPath = item.path;
                loadDir();
            } else {
                Intent i = new Intent(this, EditorActivity.class);
                i.putExtra("owner", owner); i.putExtra("repo", repo);
                i.putExtra("branch", branch); i.putExtra("path", item.path); i.putExtra("sha", item.sha);
                startActivity(i);
            }
        });
        b.rvFiles.setLayoutManager(new LinearLayoutManager(this));
        b.rvFiles.setAdapter(adapter);

        b.btnUpDir.setOnClickListener(v -> {
            if (currentPath.contains("/")) currentPath = currentPath.substring(0, currentPath.lastIndexOf("/"));
            else currentPath = "";
            loadDir();
        });

        b.tvBranchChip.setOnClickListener(v -> showBranchOrDeleteMenu());
        b.btnNewFile.setOnClickListener(v -> showNewFileDialog());
        b.btnImportFile.setOnClickListener(v -> filePicker.launch(new String[]{"*/*"}));
        b.btnImportZip.setOnClickListener(v -> {
            String[] opts = {"Add/Update files from ZIP", "Delete Old Code & Replace with ZIP"};
            new AlertDialog.Builder(this)
                    .setTitle("Import ZIP")
                    .setItems(opts, (d, which) -> {
                        wipeBeforeZip = (which == 1);
                        zipPicker.launch(new String[]{"application/zip", "application/octet-stream", "*/*"});
                    }).show();
        });

        b.tabIssues.setOnClickListener(v -> {
            Intent i = new Intent(this, IssuesActivity.class);
            i.putExtra("owner", owner); i.putExtra("repo", repo); startActivity(i);
        });
        b.tabPrs.setOnClickListener(v -> {
            Intent i = new Intent(this, PrListActivity.class);
            i.putExtra("owner", owner); i.putExtra("repo", repo); startActivity(i);
        });
        b.tabActions.setOnClickListener(v -> {
            Intent i = new Intent(this, ActionRunDetailActivity.class);
            i.putExtra("owner", owner); i.putExtra("repo", repo); startActivity(i);
        });

        loadDir();
    }

    private void showBranchOrDeleteMenu() {
        String[] opts = {"Switch Branch", "Delete This Repository"};
        new AlertDialog.Builder(this)
                .setTitle(repo)
                .setItems(opts, (d, which) -> {
                    if (which == 0) showBranchPicker();
                    else confirmDeleteRepo();
                }).show();
    }

    private void confirmDeleteRepo() {
        new AlertDialog.Builder(this)
                .setTitle("Delete Repository?")
                .setMessage("This will permanently delete " + owner + "/" + repo + " from GitHub.")
                .setPositiveButton("Delete", (d, w) -> ApiClient.get(this).deleteRepo(owner, repo)
                        .enqueue(new Callback<ResponseBody>() {
                            @Override public void onResponse(Call<ResponseBody> c, Response<ResponseBody> r) {
                                if (r.isSuccessful()) {
                                    Toast.makeText(RepoDetailActivity.this, "Repository deleted!", Toast.LENGTH_SHORT).show();
                                    finish();
                                } else {
                                    Toast.makeText(RepoDetailActivity.this, "Delete failed (" + r.code() + ")", Toast.LENGTH_SHORT).show();
                                }
                            }
                            @Override public void onFailure(Call<ResponseBody> c, Throwable t) {}
                        }))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void wipeDirectoryRecursive(String path) {
        try {
            Response<List<GitHubModels.RepoContent>> res = ApiClient.get(this).getDirContents(owner, repo, path, branch).execute();
            if (!res.isSuccessful() || res.body() == null) return;
            for (GitHubModels.RepoContent item : res.body()) {
                if ("dir".equals(item.type)) {
                    wipeDirectoryRecursive(item.path);
                } else {
                    ApiClient.get(this).deleteFile(owner, repo, item.path,
                            new GitHubModels.FileDeleteRequest("Clean old code via PocketIDE", item.sha, branch)).execute();
                }
            }
        } catch (Exception ignored) {}
    }

    private void uploadSingleFile(Uri uri) {
        String name = getFileName(uri);
        String targetPath = currentPath.isEmpty() ? name : currentPath + "/" + name;
        Toast.makeText(this, "Uploading " + name + "...", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try (InputStream is = getContentResolver().openInputStream(uri)) {
                String b64 = Base64.encodeToString(readAllBytes(is), Base64.NO_WRAP);
                String existingSha = fetchExistingSha(targetPath);
                Response<ResponseBody> res = ApiClient.get(this).updateFile(
                        owner, repo, targetPath,
                        new GitHubModels.FileUpdateRequest("Import " + name, b64, existingSha, branch)
                ).execute();
                runOnUiThread(() -> {
                    Toast.makeText(this, res.isSuccessful() ? "Uploaded: " + name : "Upload failed: " + res.code(), Toast.LENGTH_SHORT).show();
                    if (res.isSuccessful()) loadDir();
                });
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this, "Error: " + e.getMessage(), Toast.LENGTH_SHORT).show());
            }
        }).start();
    }

    private void importZipToRepo(Uri uri, boolean wipeOld) {
        Toast.makeText(this, wipeOld ? "Deleting old code & uploading ZIP..." : "Uploading ZIP...", Toast.LENGTH_LONG).show();
        new Thread(() -> {
            int uploaded = 0;
            try {
                if (wipeOld) wipeDirectoryRecursive(currentPath);
                try (InputStream is = getContentResolver().openInputStream(uri);
                     ZipInputStream zis = new ZipInputStream(new BufferedInputStream(is))) {
                    ZipEntry entry;
                    while ((entry = zis.getNextEntry()) != null) {
                        if (entry.isDirectory()) continue;
                        String entryName = entry.getName().replaceAll("^/+", "");
                        if (entryName.isEmpty() || entryName.startsWith("__MACOSX/")) continue;
                        String targetPath = currentPath.isEmpty() ? entryName : currentPath + "/" + entryName;
                        String b64 = Base64.encodeToString(readAllBytes(zis), Base64.NO_WRAP);
                        String sha = fetchExistingSha(targetPath);
                        Response<ResponseBody> res = ApiClient.get(this).updateFile(
                                owner, repo, targetPath,
                                new GitHubModels.FileUpdateRequest("Import " + entryName, b64, sha, branch)
                        ).execute();
                        if (res.isSuccessful()) uploaded++;
                    }
                }
                int count = uploaded;
                runOnUiThread(() -> {
                    Toast.makeText(this, "Done! " + count + " files pushed.", Toast.LENGTH_LONG).show();
                    loadDir();
                });
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this, "ZIP Error: " + e.getMessage(), Toast.LENGTH_LONG).show());
            }
        }).start();
    }

    private String fetchExistingSha(String path) {
        try {
            Response<GitHubModels.RepoContent> r = ApiClient.get(this).getFileContent(owner, repo, path, branch).execute();
            if (r.isSuccessful() && r.body() != null) return r.body().sha;
        } catch (Exception ignored) {}
        return null;
    }

    private byte[] readAllBytes(InputStream is) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int len;
        while ((len = is.read(buf)) != -1) bos.write(buf, 0, len);
        return bos.toByteArray();
    }

    private String getFileName(Uri uri) {
        try (Cursor c = getContentResolver().query(uri, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) return c.getString(idx);
            }
        } catch (Exception ignored) {}
        return "imported_file.txt";
    }

    private void loadDir() {
        b.tvPath.setText(repo + "/" + currentPath);
        ApiClient.get(this).getDirContents(owner, repo, currentPath, branch)
                .enqueue(new Callback<List<GitHubModels.RepoContent>>() {
                    @Override
                    public void onResponse(Call<List<GitHubModels.RepoContent>> call, Response<List<GitHubModels.RepoContent>> res) {
                        if (!isFinishing() && res.isSuccessful() && res.body() != null) adapter.submit(res.body());
                    }
                    @Override public void onFailure(Call<List<GitHubModels.RepoContent>> call, Throwable t) {}
                });
    }

    private void showBranchPicker() {
        ApiClient.get(this).getBranches(owner, repo).enqueue(new Callback<List<GitHubModels.Branch>>() {
            @Override
            public void onResponse(Call<List<GitHubModels.Branch>> call, Response<List<GitHubModels.Branch>> res) {
                if (isFinishing() || !res.isSuccessful() || res.body() == null) return;
                String[] names = new String[res.body().size()];
                for (int i = 0; i < res.body().size(); i++) names[i] = res.body().get(i).name;
                new AlertDialog.Builder(RepoDetailActivity.this)
                        .setTitle("Select Branch")
                        .setItems(names, (d, which) -> {
                            branch = names[which];
                            b.tvBranchChip.setText(branch + " ▾");
                            currentPath = "";
                            loadDir();
                        }).show();
            }
            @Override public void onFailure(Call<List<GitHubModels.Branch>> call, Throwable t) {}
        });
    }

    private void showNewFileDialog() {
        EditText et = new EditText(this);
        et.setHint("e.g. MainActivity.java");
        et.setPadding(48, 32, 48, 32);
        new AlertDialog.Builder(this)
                .setTitle("Create New File")
                .setView(et)
                .setPositiveButton("Open Editor", (d, w) -> {
                    String fn = et.getText().toString().trim();
                    if (fn.isEmpty()) return;
                    String full = currentPath.isEmpty() ? fn : currentPath + "/" + fn;
                    Intent i = new Intent(this, EditorActivity.class);
                    i.putExtra("owner", owner); i.putExtra("repo", repo);
                    i.putExtra("branch", branch); i.putExtra("path", full); i.putExtra("sha", "");
                    startActivity(i);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }
}
