package com.pinhao.app;

import android.content.Context;
import android.graphics.*;
import android.net.Uri;
import android.util.AtomicFile;
import java.io.*;
import java.security.MessageDigest;
import java.util.*;
import org.json.*;

final class DraftStore {
  private final Context context;
  private final AtomicFile draft;
  final File images;

  DraftStore(Context context) {
    this.context = context.getApplicationContext();
    images = new File(context.getFilesDir(), "images");
    images.mkdirs();
    draft = new AtomicFile(new File(context.getFilesDir(), "draft.json"));
  }

  synchronized void save(EditorState s) throws Exception {
    JSONObject data = new JSONObject();
    JSONArray photos = new JSONArray();
    for (EditorState.Photo p : s.photos) {
      JSONObject item = new JSONObject();
      item.put("path", p.path);
      item.put("digest", p.digest);
      item.put("width", p.width);
      item.put("height", p.height);
      photos.put(item);
    }
    data.put("photos", photos);
    data.put("mode", s.mode);
    data.put("gap", s.gap);
    data.put("columns", s.columns);
    data.put("width", s.width);
    data.put("paper", s.paper);
    data.put("quality", s.quality);
    data.put("expanded", s.expanded);
    data.put("panelHeight", s.panelHeight);
    FileOutputStream out = null;
    try {
      out = draft.startWrite();
      out.write(data.toString().getBytes("UTF-8"));
      draft.finishWrite(out);
    } catch (Exception e) {
      if (out != null) draft.failWrite(out);
      throw e;
    }
  }

  synchronized EditorState load() throws Exception {
    EditorState s = new EditorState();
    if (!draft.getBaseFile().exists()) return s;
    JSONObject data = new JSONObject(new String(draft.readFully(), "UTF-8"));
    JSONArray photos = data.getJSONArray("photos");
    for (int i = 0; i < photos.length(); i++) {
      JSONObject p = photos.getJSONObject(i);
      File file = new File(p.getString("path"));
      if (file.getCanonicalPath().startsWith(images.getCanonicalPath() + File.separator)
          && file.exists())
        s.photos.add(
            new EditorState.Photo(
                file.getPath(), p.getString("digest"), p.getInt("width"), p.getInt("height")));
    }
    s.mode = data.optInt("mode");
    s.gap = data.optInt("gap");
    s.columns = data.optInt("columns", 2);
    s.width = data.optInt("width", 1080);
    s.paper = data.optInt("paper", -1);
    s.quality = data.optInt("quality");
    s.expanded = data.optBoolean("expanded");
    s.panelHeight = data.optInt("panelHeight", 220);
    if (!s.photos.isEmpty()) s.plan();
    return s;
  }

  EditorState.Photo importPhoto(Uri uri) throws Exception {
    if (!"content".equals(uri.getScheme()) && !"android.resource".equals(uri.getScheme()))
      throw new IOException("来源未提供可读取的图片");
    File file = new File(images, UUID.randomUUID().toString());
    MessageDigest digest = MessageDigest.getInstance("SHA-256");
    try {
      try (InputStream in = context.getContentResolver().openInputStream(uri);
          OutputStream out = new FileOutputStream(file)) {
        if (in == null) throw new IOException("图片不可读");
        byte[] buffer = new byte[65536];
        int count;
        long total = 0;
        while ((count = in.read(buffer)) != -1) {
          total += count;
          if (total > 150_000_000 || images.getUsableSpace() < 8_000_000)
            throw new IOException("图片过大或存储空间不足");
          digest.update(buffer, 0, count);
          out.write(buffer, 0, count);
        }
      }
      int[] size = new int[2];
      Bitmap test =
          ImageDecoder.decodeBitmap(
              ImageDecoder.createSource(file),
              (decoder, info, src) -> {
                size[0] = info.getSize().getWidth();
                size[1] = info.getSize().getHeight();
                decoder.setTargetSize(1, 1);
                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
              });
      test.recycle();
      return new EditorState.Photo(file.getPath(), hex(digest.digest()), size[0], size[1]);
    } catch (Exception | OutOfMemoryError e) {
      file.delete();
      throw e;
    }
  }

  void clean(Set<String> referenced) {
    File[] files = images.listFiles();
    if (files == null) return;
    for (File file : files) if (!referenced.contains(file.getPath())) file.delete();
  }

  static String hex(byte[] bytes) {
    StringBuilder text = new StringBuilder();
    for (byte b : bytes) text.append(String.format(Locale.US, "%02x", b & 255));
    return text.toString();
  }
}
