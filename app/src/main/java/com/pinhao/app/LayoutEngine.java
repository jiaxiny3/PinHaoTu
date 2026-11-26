package com.pinhao.app;

import java.util.ArrayList;
import java.util.List;

/** Platform-independent geometry shared by previews and full-resolution export. */
public final class LayoutEngine {
    public static final int VERTICAL = 0, HORIZONTAL = 1, GRID = 2;
    public static final long EXPORT_PIXELS = 16_000_000;
    public static final int EXPORT_DIMENSION = 30_000;

    public static final class Size {
        public final int width, height;
        public Size(int width, int height) {
            if (width <= 0 || height <= 0) throw new IllegalArgumentException("Invalid image size");
            this.width = width; this.height = height;
        }
    }
    public static final class Cell {
        public final float left, top, right, bottom;
        Cell(float left, float top, float right, float bottom) {
            this.left = left; this.top = top; this.right = right; this.bottom = bottom;
        }
        public float width() { return right - left; }
        public float height() { return bottom - top; }
    }
    public static final class Plan {
        public final int width, height;
        public final List<Cell> cells;
        public final boolean reduced;
        Plan(int width, int height, List<Cell> cells, boolean reduced) {
            this.width = width; this.height = height; this.cells = cells; this.reduced = reduced;
        }
    }
    public static Plan plan(List<Size> images, int mode, int outputWidth, int gap, int columns,
                            long maxPixels, int maxDimension) {
        if (images.isEmpty() || outputWidth < 1 || gap < 0 || columns < 1 ||
                maxPixels < 1 || maxDimension < 1 || mode < 0 || mode > 2)
            throw new IllegalArgumentException("Invalid layout options");
        List<Cell> cells = new ArrayList<>();
        double height;
        if (mode == VERTICAL) {
            double y = 0;
            for (Size size : images) {
                double h = (double) outputWidth * size.height / size.width;
                cells.add(new Cell(0, (float)y, outputWidth, (float)(y + h)));
                y += h + gap;
            }
            height = y - gap;
        } else if (mode == HORIZONTAL) {
            double ratios = 0;
            for (Size size : images) ratios += (double)size.width / size.height;
            double available = outputWidth - (double)gap * (images.size() - 1);
            if (available < images.size()) throw new IllegalArgumentException("间距过大，请减小间距或提高输出宽度");
            height = available / ratios;
            double x = 0;
            for (Size size : images) {
                double w = height * size.width / size.height;
                cells.add(new Cell((float)x, 0, (float)(x + w), (float)height));
                x += w + gap;
            }
        } else {
            int cols = Math.min(columns, images.size());
            double side = (outputWidth - (double)gap * (cols - 1)) / cols;
            if (side < 1) throw new IllegalArgumentException("间距过大，请减小间距");
            int rows = (images.size() + cols - 1) / cols;
            height = rows * side + (rows - 1.0) * gap;
            for (int i = 0; i < images.size(); i++) {
                float x = (float)((i % cols) * (side + gap));
                float y = (float)((i / cols) * (side + gap));
                cells.add(new Cell(x, y, (float)(x + side), (float)(y + side)));
            }
        }
        double scale = Math.min(1, Math.min((double)maxDimension / Math.max(outputWidth, height),
                Math.sqrt(maxPixels / (outputWidth * height))));
        int width = Math.max(1, (int)Math.floor(outputWidth * scale));
        int h = Math.max(1, (int)Math.floor(height * scale));
        // Both axes use the same scale so image proportions and spacing stay consistent.
        double sx = (double)width / outputWidth, sy = (double)h / height;
        List<Cell> fitted = new ArrayList<>();
        for (Cell c : cells) fitted.add(new Cell((float)(c.left*sx), (float)(c.top*sy),
                (float)(c.right*sx), (float)(c.bottom*sy)));
        return new Plan(width, h, fitted, scale < 0.99999);
    }
}
