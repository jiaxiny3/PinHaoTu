package com.pinhao.app;

import java.util.*;

/** Editing data and bounded undo history, independent of Android views. */
public final class EditorState {
  public static final class Photo {
    public final String path, digest;
    public final int width, height;

    public Photo(String path, String digest, int width, int height) {
      this.path = path;
      this.digest = digest;
      this.width = width;
      this.height = height;
    }
  }

  public final List<Photo> photos = new ArrayList<>();
  public final Set<String> selected = new HashSet<>();
  public int mode, gap, columns = 2, width = 1080, paper = -1, quality;
  public boolean multiple, expanded;
  public int panelHeight = 220;
  private final Deque<Snapshot> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();

  private static final class Snapshot {
    final boolean multiple;
    final List<Photo> photos;
    final Set<String> selected;
    final int mode, gap, columns, width, paper, quality;

    Snapshot(EditorState s) {
      multiple = s.multiple;
      photos = new ArrayList<>(s.photos);
      selected = new HashSet<>(s.selected);
      mode = s.mode;
      gap = s.gap;
      columns = s.columns;
      width = s.width;
      paper = s.paper;
      quality = s.quality;
    }

    void apply(EditorState s) {
      s.multiple = multiple;
      s.photos.clear();
      s.photos.addAll(photos);
      s.selected.clear();
      s.selected.addAll(selected);
      s.mode = mode;
      s.gap = gap;
      s.columns = columns;
      s.width = width;
      s.paper = paper;
      s.quality = quality;
    }
  }

  public void checkpoint() {
    undo.addLast(new Snapshot(this));
    while (undo.size() > 20) undo.removeFirst();
    redo.clear();
  }

  public boolean canUndo() {
    return !undo.isEmpty();
  }

  public boolean canRedo() {
    return !redo.isEmpty();
  }

  public void undo() {
    if (!canUndo()) return;
    redo.addLast(new Snapshot(this));
    undo.removeLast().apply(this);
  }

  public void redo() {
    if (!canRedo()) return;
    undo.addLast(new Snapshot(this));
    redo.removeLast().apply(this);
  }

  public void remove(Set<String> paths) {
    if (paths.isEmpty()) return;
    checkpoint();
    photos.removeIf(p -> paths.contains(p.path));
    selected.removeAll(paths);
  }

  /** insertionIndex is a boundary in the original list, including its final boundary. */
  public void move(Set<String> paths, int insertionIndex) {
    List<Photo> moving = new ArrayList<>(), remaining = new ArrayList<>();
    int before = 0;
    for (int i = 0; i < photos.size(); i++) {
      Photo p = photos.get(i);
      if (paths.contains(p.path)) {
        moving.add(p);
        if (i < insertionIndex) before++;
      } else remaining.add(p);
    }
    int target = Math.max(0, Math.min(remaining.size(), insertionIndex - before));
    remaining.addAll(target, moving);
    if (remaining.equals(photos)) return;
    checkpoint();
    photos.clear();
    photos.addAll(remaining);
  }

  public Set<String> referencedPaths() {
    Set<String> paths = new HashSet<>();
    for (Photo p : photos) paths.add(p.path);
    for (Snapshot s : undo) for (Photo p : s.photos) paths.add(p.path);
    for (Snapshot s : redo) for (Photo p : s.photos) paths.add(p.path);
    return paths;
  }

  public LayoutEngine.Plan plan() {
    List<LayoutEngine.Size> sizes = new ArrayList<>();
    int outputWidth = width;
    for (Photo p : photos) {
      sizes.add(new LayoutEngine.Size(p.width, p.height));
      if (width == 0) outputWidth = Math.max(outputWidth, p.width);
    }
    return LayoutEngine.plan(
        sizes,
        mode,
        outputWidth,
        gap,
        columns,
        LayoutEngine.EXPORT_PIXELS,
        LayoutEngine.EXPORT_DIMENSION);
  }
}
