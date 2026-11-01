package com.mathworksheet.figuretemplate;

/** 그림 틀 공용 도형 계산(도 단위) */
final class Geometry {

    private Geometry() {
    }

    static double dir(double x1, double y1, double x2, double y2) {
        return Math.toDegrees(Math.atan2(y2 - y1, x2 - x1));
    }

    /**
     * 꼭짓점 (vx, vy)에서 두 점 쪽 변 사이의 각에 표시를 그리고 이등분선 쪽에 글자를 둔다.
     *
     * @param label 각 표시 글자(없으면 null)
     * @param right 직각이면 정사각형 표시
     * @param mark  호를 그릴지(직각이 아닐 때)
     */
    static void angle(Sketch s, double vx, double vy, double px, double py, double qx, double qy,
                      String label, boolean right, boolean mark) {
        double a1 = dir(vx, vy, px, py);
        double a2 = dir(vx, vy, qx, qy);
        double extent = Sketch.normalize(a2 - a1);
        if (extent > 180) {
            double t = a1;
            a1 = a2;
            a2 = t;
            extent = 360 - extent;
        }
        double bisector = a1 + extent / 2;
        double r = extent < 35 ? 4.8 : extent > 120 ? 2.6 : 3.2;
        if (right) {
            s.rightAngle(vx, vy, a1, a2, 2.0);
            r = 2.4;
        } else if (mark) {
            s.angleMark(vx, vy, a1, a2, r);
        }
        if (label != null) {
            // 좁은 각은 글자를 더 멀리(두 변 사이에 들어가게)
            double gap = r + 0.5 + (extent < 35 ? 2.0 : extent < 60 ? 0.8 : 0);
            s.labelDir(label, vx, vy, bisector, gap);
        }
    }

    /** 변 (x1,y1)-(x2,y2)의 가운데에서 점 (ox, oy)의 반대쪽으로 글자 */
    static void sideLabel(Sketch s, String label, double x1, double y1, double x2, double y2, double ox, double oy) {
        if (label == null) {
            return;
        }
        double mx = (x1 + x2) / 2, my = (y1 + y2) / 2;
        double nx = -(y2 - y1), ny = x2 - x1;
        if (nx * (ox - mx) + ny * (oy - my) > 0) {
            nx = -nx;
            ny = -ny;
        }
        s.label(label, mx, my, nx, ny, 0.7);
    }
}
