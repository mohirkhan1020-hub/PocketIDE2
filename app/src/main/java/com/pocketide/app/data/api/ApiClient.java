package com.pocketide.app.data.api;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;
import com.pocketide.app.util.TokenStore;
import java.util.concurrent.TimeUnit;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

public class ApiClient {
    private static final String BASE_URL = "https://api.github.com/";
    private static volatile GitHubApi INSTANCE;
    private static volatile OkHttpClient HTTP_CLIENT;

    public static OkHttpClient getHttpClient() {
        if (HTTP_CLIENT == null) {
            synchronized (ApiClient.class) {
                if (HTTP_CLIENT == null) {
                    HTTP_CLIENT = new OkHttpClient.Builder()
                            .connectTimeout(30, TimeUnit.SECONDS)
                            .readTimeout(60, TimeUnit.SECONDS)
                            .writeTimeout(60, TimeUnit.SECONDS)
                            .build();
                }
            }
        }
        return HTTP_CLIENT;
    }

    public static GitHubApi get(Context ctx) {
        if (INSTANCE == null) {
            synchronized (ApiClient.class) {
                if (INSTANCE == null) {
                    Context appCtx = ctx.getApplicationContext();
                    OkHttpClient client = getHttpClient().newBuilder()
                            .addInterceptor(chain -> {
                                TokenStore store = new TokenStore(appCtx);
                                Request.Builder rb = chain.request().newBuilder()
                                        .header("Accept", "application/vnd.github+json")
                                        .header("X-GitHub-Api-Version", "2022-11-28");
                                String tok = store.getToken();
                                if (!tok.isEmpty()) {
                                    rb.header("Authorization", "Bearer " + tok);
                                }
                                Response res = chain.proceed(rb.build());
                                if (res.code() == 403) {
                                    String rem = res.header("X-RateLimit-Remaining");
                                    String msg = "0".equals(rem)
                                            ? "GitHub API rate limit reached (403). Try later."
                                            : "GitHub 403: Token missing permission (enable repo, workflow, delete_repo).";
                                    new Handler(Looper.getMainLooper()).post(() ->
                                            Toast.makeText(appCtx, msg, Toast.LENGTH_LONG).show());
                                }
                                return res;
                            }).build();

                    INSTANCE = new Retrofit.Builder()
                            .baseUrl(BASE_URL)
                            .client(client)
                            .addConverterFactory(GsonConverterFactory.create())
                            .build()
                            .create(GitHubApi.class);
                }
            }
        }
        return INSTANCE;
    }
}
