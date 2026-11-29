package entities;

import de.gurkenlabs.litiengine.Game;
import de.gurkenlabs.litiengine.environment.Environment;
import level.RoomData;
import weapons.WeaponCollision;

import java.awt.Shape;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;

/**
 * Tiện ích kiểm tra tường/vật cản và cắt vùng hiệu ứng theo đường ngắm thực tế,
 * dùng chung cho đạn, cận chiến, boss và kỹ năng nguyên tố.
 */
public final class WallRayHelper {

    private WallRayHelper() {
    }

    /** Kiểm tra một ô vuông bán kính halfSize quanh (x, y) có chạm tường/cửa đóng/vật cản không. */
    public static boolean isPointBlocked(double x, double y, double halfSize) {
        double size = Math.max(1.5, halfSize * 2.0);
        Rectangle2D box = new Rectangle2D.Double(x - halfSize, y - halfSize, size, size);

        RoomData room = RoomData.current();
        if (room != null && room.blocks(box)) {
            return true;
        }
        Environment env = Game.world().environment();
        return env != null && WeaponCollision.isBlocked(env, box, null);
    }

    /** Kiểm tra đoạn thẳng (x1, y1) -> (x2, y2) có thông thoáng (không bị tường/cột/cửa chặn) không. */
    public static boolean hasLineOfSight(double x1, double y1, double x2, double y2) {
        double dist = Math.hypot(x2 - x1, y2 - y1);
        if (dist <= 2.0) {
            return true;
        }
        double angle = Math.atan2(y2 - y1, x2 - x1);
        double clear = raycastDistance(x1, y1, angle, dist, 1.5);
        return clear >= dist - 2.0;
    }

    /** Dò tia từ (startX, startY) theo góc angleRad (hệ màn hình, y hướng xuống), tối đa maxDist. */
    public static double raycastDistance(double startX, double startY, double angleRad, double maxDist, double halfProbe) {
        if (maxDist <= 0) {
            return 0.0;
        }
        double cos = Math.cos(angleRad);
        double sin = Math.sin(angleRad);
        double step = 2.0;

        for (double d = step; d <= maxDist; d += step) {
            double px = startX + cos * d;
            double py = startY + sin * d;
            if (isPointBlocked(px, py, halfProbe)) {
                return Math.max(0.0, d - step);
            }
        }

        if (isPointBlocked(startX + cos * maxDist, startY + sin * maxDist, halfProbe)) {
            return Math.max(0.0, maxDist - step);
        }
        return maxDist;
    }

    /**
     * Tạo đa giác cắt theo tường trong tọa độ viewport cho vùng hình quạt hoặc hình tròn quanh (worldCx, worldCy).
     * Trả về null nếu chưa có môi trường/phòng.
     */
    public static Shape createWallClipFan(double worldCx, double worldCy, double maxRadius,
                                          double startAngleRad, double sweepRad) {
        if (maxRadius <= 0 || Math.abs(sweepRad) < 1e-4) {
            return null;
        }
        if (RoomData.current() == null && Game.world().environment() == null) {
            return null;
        }

        boolean fullCircle = Math.abs(sweepRad) >= Math.PI * 2.0 - 1e-3;
        int steps = Math.max(8, (int) Math.ceil(Math.toDegrees(Math.abs(sweepRad)) / 4.0));
        double castRadius = maxRadius + 2.0;

        Path2D.Double path = new Path2D.Double();
        if (!fullCircle) {
            Point2D cv = toViewport(worldCx, worldCy);
            path.moveTo(cv.getX(), cv.getY());
        }

        for (int i = 0; i <= steps; i++) {
            double t = (double) i / steps;
            double angle = startAngleRad + sweepRad * t;
            double d = raycastDistance(worldCx, worldCy, angle, castRadius, 1.5);
            double wx = worldCx + Math.cos(angle) * d;
            double wy = worldCy + Math.sin(angle) * d;
            Point2D pv = toViewport(wx, wy);
            if (fullCircle && i == 0) {
                path.moveTo(pv.getX(), pv.getY());
            } else {
                path.lineTo(pv.getX(), pv.getY());
            }
        }
        path.closePath();
        return path;
    }

    private static Point2D toViewport(double wx, double wy) {
        Point2D p = new Point2D.Double(wx, wy);
        return (Game.world().camera() != null)
                ? Game.world().camera().getViewportLocation(p)
                : p;
    }
}
