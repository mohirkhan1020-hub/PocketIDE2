package com.pocketide.app.ui.artifacts;

import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.Settings;
import android.view.*;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.pocketide.app.data.api.ApiClient;
import com.pocketide.app.data.model.GitHubModels;
import com.pocketide.app.databinding.ActivityArtifactsBinding;
import com.pocketide.app.databinding.ItemArtifactBinding;
import com.pocketide.app.util.ApkInstaller;
import com.pocketide.app.util.TokenStore;
import com.pocketide.app.util.ZipUtil;
import java.io.*;
import java.util.*;
import okhttp3.*;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class ArtifactsActivity extends AppCompatActivity {
    private ActivityArtifactsBinding b;
    private final List<GitHubModels.Artifact> list = new ArrayList<>();
    private ArtifactAdapter adapter;
    private File lastApkFile;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivityArtifactsBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());

        String owner = getIntent().getStringExtra("owner");
        String repo = getIntent().getStringExtra("repo");
        long runId = getIntent().getLongExtra("run_id", 0);

        b.btnBack.setOnClickListener(v -> finish());
        adapter = new ArtifactAdapter();
        b.rvArtifacts.setLayoutManager(new LinearLayoutManager(this));
        b.rvArtifacts.setAdapter(adapter);

        b.btnInstallApk.setOnClickListener(v -> {
            if (lastApkFile == null || !lastApkFile.exists()) {
                Toast.makeText(this, "Download an APK artifact first", Toast.LENGTH_SHORT).show();
                return;
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !getPackageManager().canRequestPackageInstalls()) {
                startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName())));
                Toast.makeText(this, "Allow install permission and tap Install APK again", Toast.LENGTH_LONG).show();
                return;
            }
            ApkInstaller.installApk(this, lastApkFile);
        });

        if (runId > 0 && owner != null && repo != null) {
            ApiClient.get(this).getRunArtifacts(owner, repo, runId)
                    .enqueue(new Callback<GitHubModels.ArtifactsResponse>() {
                        @Override
                        public void onResponse(Call<GitHubModels.ArtifactsResponse> call, Response<GitHubModels.ArtifactsResponse> res) {
                            if (!isFinishing() && res.isSuccessful() && res.body() != null && res.body().artifacts != null) {
                                list.clear();
                                list.addAll(res.body().artifacts);
                                adapter.notifyDataSetChanged();
                            }
                        }
                        @Override public void onFailure(Call<GitHubModels.ArtifactsResponse> call, Throwable t) {}
                    });
        }
    }

    private void downloadArtifact(GitHubModels.Artifact a, ItemArtifactBinding vb) {
        vb.pbDownload.setVisibility(View.VISIBLE);
        vb.pbDownload.setIndeterminate(true);
        String tok = new TokenStore(this).getToken();

        // Step 1: Request GitHub API without auto-redirect so we can strip Authorization header for Azure Blob URL
        OkHttpClient noRedirect = new OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).build();
        Request req1 = new Request.Builder()
                .url(a.downloadUrl)
                .header("Authorization", "Bearer " + tok)
                .header("Accept", "application/vnd.github+json")
                .build();

        noRedirect.newCall(req1).enqueue(new okhttp3.Callback() {
            @Override public void onFailure(@NonNull okhttp3.Call call, @NonNull IOException e) {
                runOnUiThread(() -> {
                    vb.pbDownload.setVisibility(View.GONE);
                    Toast.makeText(ArtifactsActivity.this, "Download error: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                });
            }
            @Override public void onResponse(@NonNull okhttp3.Call call, @NonNull okhttp3.Response res1) throws IOException {
                String redirectUrl = res1.header("Location");
                res1.close();
                String finalUrl = (redirectUrl != null && !redirectUrl.isEmpty()) ? redirectUrl : a.downloadUrl;
                downloadDirectFile(finalUrl, a.name, vb);
            }
        });
    }

    private void downloadDirectFile(String url, String name, ItemArtifactBinding vb) {
        OkHttpClient client = new OkHttpClient();
        Request req = new Request.Builder().url(url).build();
        client.newCall(req).enqueue(new okhttp3.Callback() {
            @Override public void onFailure(@NonNull okhttp3.Call call, @NonNull IOException e) {
                runOnUiThread(() -> {
                    vb.pbDownload.setVisibility(View.GONE);
                    Toast.makeText(ArtifactsActivity.this, "Download failed", Toast.LENGTH_SHORT).show();
                });
            }
            @Override public void onResponse(@NonNull okhttp3.Call call, @NonNull okhttp3.Response res) throws IOException {
                if (!res.isSuccessful() || res.body() == null) {
                    runOnUiThread(() -> {
                        vb.pbDownload.setVisibility(View.GONE);
                        Toast.makeText(ArtifactsActivity.this, "HTTP " + res.code(), Toast.LENGTH_SHORT).show();
                    });
                    return;
                }
                File dir = new File(getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "PocketIDE");
                if (!dir.exists()) dir.mkdirs();
                File zipFile = new File(dir, name + ".zip");
                try (InputStream is = res.body().byteStream(); FileOutputStream fos = new FileOutputStream(zipFile)) {
                    byte[] buf = new byte[8192];
                    int len;
                    while ((len = is.read(buf)) != -1) fos.write(buf, 0, len);
                }
                File extractDir = new File(dir, name);
                ZipUtil.unzip(zipFile, extractDir);
                findApk(extractDir);
                runOnUiThread(() -> {
                    vb.pbDownload.setVisibility(View.GONE);
                    Toast.makeText(ArtifactsActivity.this, lastApkFile != null ? "APK Ready! Tap Install APK" : "Downloaded & Extracted!", Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private void findApk(File dir) {
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f.isDirectory()) findApk(f);
            else if (f.getName().endsWith(".apk")) lastApkFile = f;
        }
    }

    class ArtifactAdapter extends RecyclerView.Adapter<ArtifactAdapter.VH> {
        @NonNull @Override
        public VH onCreateViewHolder(@NonNull ViewGroup p, int vt) {
            return new VH(ItemArtifactBinding.inflate(LayoutInflater.from(p.getContext()), p, false));
        }
        @Override
        public void onBindViewHolder(@NonNull VH h, int pos) {
            GitHubModels.Artifact a = list.get(pos);
            h.vb.tvArtifactName.setText(a.name);
            h.vb.tvArtifactSize.setText(String.format(Locale.US, "%.2f MB", a.sizeInBytes / (1024f * 1024f)));
            h.vb.btnDownload.setOnClickListener(v -> downloadArtifact(a, h.vb));
        }
        @Override public int getItemCount() { return list.size(); }
        class VH extends RecyclerView.ViewHolder {
            final ItemArtifactBinding vb;
            VH(ItemArtifactBinding vb) { super(vb.getRoot()); this.vb = vb; }
        }
    }
}
