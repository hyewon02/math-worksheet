package com.mathworksheet.split;

import com.fasterxml.jackson.databind.JsonNode;

/** 사진 속 사각형(픽셀, 왼쪽 위 기준) */
public record Box(int x, int y, int width, int height) {

    /** Mathpix의 꼭짓점 좌표({@code cnt}: [[x, y], …])를 감싸는 사각형. 좌표가 없으면 null */
    public static Box ofContour(JsonNode cnt) {
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE;
        for (JsonNode p : cnt) {
            minX = Math.min(minX, p.get(0).asInt());
            maxX = Math.max(maxX, p.get(0).asInt());
            minY = Math.min(minY, p.get(1).asInt());
            maxY = Math.max(maxY, p.get(1).asInt());
        }
        return minX == Integer.MAX_VALUE ? null : new Box(minX, minY, maxX - minX, maxY - minY);
    }

    public int right() {
        return x + width;
    }

    public int bottom() {
        return y + height;
    }

    public boolean containsCenterOf(Box other) {
        int cx = other.x + other.width / 2;
        int cy = other.y + other.height / 2;
        return cx >= x && cx <= right() && cy >= y && cy <= bottom();
    }

    public Box union(Box o) {
        int nx = Math.min(x, o.x);
        int ny = Math.min(y, o.y);
        return new Box(nx, ny, Math.max(right(), o.right()) - nx, Math.max(bottom(), o.bottom()) - ny);
    }

    /** 여백을 두르고 사진 안으로 자른다 */
    public Box padded(int margin, int imageWidth, int imageHeight) {
        int nx = Math.max(0, x - margin);
        int ny = Math.max(0, y - margin);
        int r = imageWidth > 0 ? Math.min(imageWidth, right() + margin) : right() + margin;
        int b = imageHeight > 0 ? Math.min(imageHeight, bottom() + margin) : bottom() + margin;
        return new Box(nx, ny, r - nx, b - ny);
    }
}
