package com.pinhao.app;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.provider.Settings;
import java.io.*;
import java.net.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.*;

final class Updater {
  private final MainActivity activity;
  private final ExecutorService worker = Executors.newSingleThreadExecutor();
  private final AtomicBoolean cancelled = new AtomicBoolean();
  private boolean running, closed, waitingPermission;
  private JSONObject latest;

  Updater(MainActivity activity) {
    this.activity = activity;
    cleanup();
  }

  void autoCheck() {
    android.content.SharedPreferences prefs = activity.getPreferences(0);
    if (prefs.getBoolean("autoUpdate", true)
        && System.currentTimeMillis() - prefs.getLong("lastCheck", 0) > 86400000) check(false);
  }

  void check(boolean manual) {
    if (running) return;
    running = true;
    if (manual) activity.notice("正在检查更新…");
    activity.getPreferences(0).edit().putLong("lastCheck", System.currentTimeMillis()).apply();
    worker.execute(
        () -> {
          try {
            JSONObject release =
                new JSONObject(
                    text("https://api.github.com/repos/jiaxiny3/PinHaoTu/releases/latest"));
            if (release.optBoolean("draft") || release.optBoolean("prerelease"))
              throw new IOException("尚无正式版本");
            String tag = release.getString("tag_name");
            PackageInfo current =
                activity.getPackageManager().getPackageInfo(activity.getPackageName(), 0);
            boolean newer = compare(tag, current.versionName) > 0;
            activity.runOnUiThread(
                () -> {
                  running = false;
                  if (closed) return;
                  activity.notice("");
                  if (!newer) {
                    if (manual) activity.message("已是最新版本", "当前版本 " + current.versionName);
                    return;
                  }
                  if (!manual
                      && tag.equals(activity.getPreferences(0).getString("ignoredVersion", "")))
                    return;
                  latest = release;
                  new AlertDialog.Builder(activity)
                      .setTitle("发现新版本 " + tag)
                      .setMessage(release.optString("body", "有新版本可用"))
                      .setNegativeButton("稍后", null)
                      .setNeutralButton(
                          "忽略此版本",
                          (d, w) ->
                              activity
                                  .getPreferences(0)
                                  .edit()
                                  .putString("ignoredVersion", tag)
                                  .apply())
                      .setPositiveButton("立即更新", (d, w) -> download())
                      .show();
                });
          } catch (Exception e) {
            activity.runOnUiThread(
                () -> {
                  running = false;
                  if (!closed) {
                    activity.notice("");
                    if (manual)
                      activity.message("检查更新失败", "请确认网络可访问 GitHub 后重试。可能遇到网络中断或 GitHub 访问限流。");
                  }
                });
          }
        });
  }

  static int compare(String left, String right) {
    String[] a = left.replaceFirst("^v", "").split("\\."),
        b = right.replaceFirst("^v", "").split("\\.");
    for (int i = 0; i < Math.max(a.length, b.length); i++) {
      int x = i < a.length ? Integer.parseInt(a[i]) : 0,
          y = i < b.length ? Integer.parseInt(b[i]) : 0;
      if (x != y) return Integer.compare(x, y);
    }
    return 0;
  }

  private void download() {
    if (running) return;
    running = true;
    cancelled.set(false);
    ProgressDialog progress = new ProgressDialog(activity);
    progress.setTitle("下载更新");
    progress.setMessage("连接 GitHub…");
    progress.setCancelable(false);
    progress.setButton(-2, "取消", (d, w) -> cancelled.set(true));
    progress.show();
    worker.execute(
        () -> {
          File target = new File(activity.getCacheDir(), "update.apk"),
              partial = new File(activity.getCacheDir(), "update-download.apk");
          try {
            JSONArray assets = latest.getJSONArray("assets");
            JSONObject apk = null;
            for (int i = 0; i < assets.length(); i++) {
              JSONObject item = assets.getJSONObject(i);
              if (item.getString("name").endsWith(".apk")) {
                if (apk != null) throw new IOException("存在多个 APK");
                apk = item;
              }
            }
            if (apk == null) throw new IOException("没有安装包");
            String expected = apk.optString("digest", "");
            if (!expected.startsWith("sha256:")) {
              String checksums = null;
              for (int i = 0; i < assets.length(); i++) {
                JSONObject item = assets.getJSONObject(i);
                if ("SHA256SUMS.txt".equals(item.getString("name")))
                  checksums = text(item.getString("browser_download_url"));
              }
              if (checksums == null) throw new IOException("缺少校验值");
              for (String line : checksums.split("\n")) {
                String[] parts = line.trim().split("\\s+");
                if (parts.length == 2 && parts[1].equals(apk.getString("name")))
                  expected = "sha256:" + parts[0];
              }
            }
            if (!expected.matches("sha256:[0-9a-fA-F]{64}")) throw new IOException("校验值无效");
            long size = apk.getLong("size");
            if (size <= 0
                || size > 200_000_000
                || target.getParentFile().getUsableSpace() < size + 8_000_000)
              throw new IOException("存储空间不足或文件过大");
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream in = open(apk.getString("browser_download_url"));
                OutputStream out = new FileOutputStream(partial)) {
              byte[] buffer = new byte[65536];
              int n;
              long total = 0;
              while ((n = in.read(buffer)) != -1) {
                ImageExport.check(cancelled);
                total += n;
                if (total > size) throw new IOException("文件大小不匹配");
                digest.update(buffer, 0, n);
                out.write(buffer, 0, n);
                final int percent = (int) (total * 100 / size);
                activity.runOnUiThread(
                    () -> {
                      if (!closed) progress.setMessage("已下载 " + percent + "%");
                    });
              }
              if (total != size) throw new IOException("文件不完整");
            }
            ImageExport.check(cancelled);
            if (!expected.substring(7).equalsIgnoreCase(DraftStore.hex(digest.digest())))
              throw new IOException("SHA256 校验失败");
            validate(partial);
            if (target.exists() && !target.delete()) throw new IOException("旧安装包无法清理");
            if (!partial.renameTo(target)) throw new IOException("无法保存安装包");
            activity.runOnUiThread(
                () -> {
                  progress.dismiss();
                  running = false;
                  if (!closed && !cancelled.get()) install();
                });
          } catch (Exception e) {
            partial.delete();
            String reason = e.getMessage();
            activity.runOnUiThread(
                () -> {
                  progress.dismiss();
                  running = false;
                  if (!closed && !cancelled.get())
                    new AlertDialog.Builder(activity)
                        .setTitle("更新未完成")
                        .setMessage(reason + "\n可以稍后重试。")
                        .setNegativeButton("稍后", null)
                        .setPositiveButton("重试", (d, w) -> download())
                        .show();
                });
          }
        });
  }

  private void validate(File apk) throws Exception {
    PackageManager pm = activity.getPackageManager();
    PackageInfo downloaded =
        pm.getPackageArchiveInfo(apk.getPath(), PackageManager.GET_SIGNING_CERTIFICATES);
    PackageInfo current =
        pm.getPackageInfo(activity.getPackageName(), PackageManager.GET_SIGNING_CERTIFICATES);
    if (downloaded == null
        || !current.packageName.equals(downloaded.packageName)
        || downloaded.getLongVersionCode() <= current.getLongVersionCode())
      throw new IOException("包名或版本校验失败");
    if (downloaded.signingInfo == null || current.signingInfo == null)
      throw new IOException("缺少签名");
    Signature[] a = downloaded.signingInfo.getApkContentsSigners(),
        b = current.signingInfo.getApkContentsSigners();
    if (a.length != b.length) throw new IOException("签名不匹配");
    for (int i = 0; i < a.length; i++) if (!a[i].equals(b[i])) throw new IOException("签名不匹配，已停止安装");
  }

  private void install() {
    try {
      validate(new File(activity.getCacheDir(), "update.apk"));
      if (!activity.getPackageManager().canRequestPackageInstalls()) {
        new AlertDialog.Builder(activity)
            .setTitle("允许安装更新")
            .setMessage("请在系统设置中允许拼好图安装应用，返回后继续安装。")
            .setNegativeButton("稍后", null)
            .setPositiveButton(
                "前往设置",
                (d, w) -> {
                  waitingPermission = true;
                  activity.startActivity(
                      new Intent(
                          Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                          Uri.parse("package:" + activity.getPackageName())));
                })
            .show();
        return;
      }
      activity.persist();
      Intent intent =
          new Intent(Intent.ACTION_VIEW)
              .setDataAndType(
                  Uri.parse("content://" + activity.getPackageName() + ".updates/update.apk"),
                  "application/vnd.android.package-archive")
              .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
      activity.startActivity(intent);
    } catch (Exception e) {
      activity.message("无法安装更新", e.getMessage() + "。可到项目发布页面下载更新。");
    }
  }

  void resumeInstall() {
    if (waitingPermission) {
      waitingPermission = false;
      if (activity.getPackageManager().canRequestPackageInstalls()) install();
    }
  }

  private void cleanup() {
    File file = new File(activity.getCacheDir(), "update.apk");
    if (!file.exists()) return;
    try {
      validate(file);
    } catch (Exception e) {
      file.delete();
    }
  }

  private static boolean allowed(String host) {
    return host.equals("api.github.com")
        || host.equals("github.com")
        || host.equals("objects.githubusercontent.com")
        || host.equals("release-assets.githubusercontent.com")
        || host.equals("github-releases.githubusercontent.com");
  }

  private InputStream open(String address) throws IOException {
    URL url = new URL(address);
    for (int i = 0; i < 6; i++) {
      if (!"https".equals(url.getProtocol()) || !allowed(url.getHost()))
        throw new IOException("更新地址不受信任");
      HttpURLConnection connection = (HttpURLConnection) url.openConnection();
      connection.setConnectTimeout(15000);
      connection.setReadTimeout(20000);
      connection.setInstanceFollowRedirects(false);
      connection.setRequestProperty("User-Agent", "PinHaoTu-Updater");
      connection.setRequestProperty("Accept", "application/vnd.github+json");
      int code = connection.getResponseCode();
      if (code >= 300 && code < 400) {
        String location = connection.getHeaderField("Location");
        connection.disconnect();
        if (location == null) throw new IOException("无效跳转");
        url = new URL(url, location);
        continue;
      }
      if (code != 200) {
        connection.disconnect();
        throw new IOException("GitHub 返回 " + code);
      }
      return new FilterInputStream(connection.getInputStream()) {
        @Override
        public void close() throws IOException {
          try {
            super.close();
          } finally {
            connection.disconnect();
          }
        }
      };
    }
    throw new IOException("重定向次数过多");
  }

  private String text(String url) throws IOException {
    try (InputStream in = open(url);
        ByteArrayOutputStream out = new ByteArrayOutputStream()) {
      byte[] buffer = new byte[8192];
      int n;
      while ((n = in.read(buffer)) != -1) {
        out.write(buffer, 0, n);
        if (out.size() > 2_000_000) throw new IOException("响应过大");
      }
      return out.toString("UTF-8");
    }
  }

  void close() {
    closed = true;
    cancelled.set(true);
    worker.shutdownNow();
  }
}
