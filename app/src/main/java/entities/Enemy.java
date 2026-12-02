package entities;

import de.gurkenlabs.litiengine.Game;
import de.gurkenlabs.litiengine.IUpdateable;
import de.gurkenlabs.litiengine.entities.Creature;
import de.gurkenlabs.litiengine.entities.ICombatEntity;
import de.gurkenlabs.litiengine.util.geom.GeometricUtilities;
import de.gurkenlabs.litiengine.graphics.animation.Animation;
import de.gurkenlabs.litiengine.resources.Resources;
import de.gurkenlabs.litiengine.Direction;
import java.util.concurrent.ThreadLocalRandom;
import level.PathField;
import level.RoomData;

import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/**
 * Lớp trừu tượng cơ sở (Base Class) cho tất cả các loại Enemy trong game.
 * Được thiết kế dùng chung để hai người có thể phát triển độc lập:
 * - Người 1: Kế thừa để làm quái đánh gần (MeleeEnemy)
 * - Người 2: Kế thừa để làm quái đánh xa (RangedEnemy)
 */
public abstract class Enemy extends Creature implements IUpdateable {

    public static final int TEAM_PLAYER = 1;   // người chơi và mọi thứ cùng phe (TrainingDummy, đồng minh)
    public static final int TEAM_ENEMY = 2;    // quái vật và đạn của quái

    // Sát thương gây ra cho người chơi
    protected int damage;

    // Phạm vi tấn công (pixel). Đánh gần: ~40-60px, Đánh xa: ~200-300px
    protected double attackRange;

    // Phạm vi phát hiện người chơi để bắt đầu đuổi theo hoặc tấn công
    protected double detectionRange;

    // Thời gian hồi chiêu giữa 2 lần tấn công liên tiếp (mili-giây)
    protected long attackCooldownMs;

    // Thời điểm tấn công gần nhất
    protected long lastAttackTime;

    private static final long RETARGET_INTERVAL_MS = 150;

    protected ICombatEntity target;

    private long lastRetargetTime = 0;

    // Di chuyển tự quản (không dùng Game.physics().move)
    protected float moveSpeed;            // pixel mỗi giây
    private long lastTickTime = 0;
    protected double tickSeconds = 0;     // thời gian thật từ tick trước (giây), đã giới hạn

    private double footWidth = 10;
    private double footHeight = 8;

    private static final double SEPARATION_RADIUS = 12;   // khoảng cách tối thiểu giữa tâm hai thực thể (pixel)
    private static final double SEPARATION_SPEED = 60;    // tốc độ tách tối đa (pixel mỗi giây)

    private long knockbackMs = 100;              // thời gian bị đẩy lùi (nằm trong thời gian choáng)
    protected double knockbackDistance = 14;      // quãng bị đẩy lùi (pixel)
    private static final long TRAP_BOUNCE_COOLDOWN_MS = 280;
    private static final double TRAP_BOUNCE_DISTANCE = 24;
    private long lastTrapBounceTime = 0;

    private long knockbackBeginTime = 0;         // lúc bắt đầu đợt đẩy hiện tại
    private double knockbackActiveDistance = 0;  // quãng của đợt đẩy hiện tại (0 = không đẩy)
    private double knockbackAppliedDist = 0;     // đã đẩy được bao xa trong đợt này
    private double knockbackDirX;                // hướng đẩy (vector đơn vị), (0,0) = không đẩy
    private double knockbackDirY;

    private int lastKnownHp;                     // mốc máu để phát hiện bị đánh

    private boolean deathScheduled = false;

    protected MonsterType type;   // loại quái (phe, tên sprite); null thì không có hiệu ứng mặc định

    private static final long FLASH_MS = 80;

    // Nhận biết và nhà
    protected double hearingRange = 48;   // nghe thấy ở khoảng cách này dù có tường chắn (pixel)
    protected Point2D home;               // điểm quay về (tâm hộp chân), mặc định là nơi sinh ra

    // [GĐ11] Hướng nhìn hiện tại (chỉ trái hoặc phải) và các animation hành động đã tạo
    private boolean facingLeft = false;
    private final Map<String, Animation> actionAnimations = new HashMap<>();

    private final String spriteName;   // [GĐ11] tên sprite (có hậu tố _elite với quái elite), dùng để tìm sheet hành động

    // [GĐ10] Hành vi lúc chờ
    private Point2D idleSpot;                  // điểm đang đi tới (tâm chân), null nếu đang đứng
    private long idleNextActionAt = 0;         // lúc được làm hành động tiếp theo
    private long idleSpotDeadline = 0;         // quá hạn này mà chưa tới thì bỏ (phòng kẹt vật cản)
    private double patrolRadius = 56;                    // "lãnh thổ": bán kính quanh nhà mà quái đi tuần (pixel)
    private static final double PATROL_MIN_STEP = 18;    // mỗi chặng tuần tra cách nhà tối thiểu bấy nhiêu pixel
    private static final double PATROL_SPEED_SCALE = 0.5;

    private static final int DEATH_ANIM_MS = 420;       // tổng thời gian animation đổ gục (3 frame)
    private static final int DEATH_BURST_AT_MS = 330;   // tan thành pixel ở lúc này


    // =====================================================================
    //  Tìm mục tiêu
    // =====================================================================

    /** Tìm lại mục tiêu định kỳ; Boss luôn nhìn thấy toàn màn, quái thường mất tầm nhìn sẽ đứng yên. */
    private void refreshTarget(long now) {
        if (!canRetarget()) {
            return;
        }
        if (alwaysSeesTarget()) {
            if (!hasValidTarget() || now - lastRetargetTime >= RETARGET_INTERVAL_MS) {
                lastRetargetTime = now;
                this.target = findNearest(Double.MAX_VALUE, false);
            }
            return;
        }
        if (hasValidTarget() && canPerceive(target) && now - lastRetargetTime < RETARGET_INTERVAL_MS) {
            return;
        }
        lastRetargetTime = now;
        ICombatEntity seen = findNearestTarget();
        if (seen != null) {
            this.target = seen;
        } else if (!hasValidTarget() || !retainsOutOfSightTarget()) {
            this.target = null;
        }
    }

    protected ICombatEntity findNearestTarget() {
        return findNearest(detectionRange, true);
    }

    /** Thực thể kẻ địch còn sống gần nhất trong bán kính radius; needPerception: chỉ tính những gì quái nhận biết được. */
    protected ICombatEntity findNearest(double radius, boolean needPerception) {
        if (Game.world().environment() == null) {
            return null;
        }
        ICombatEntity best = null;
        double bestDist = Double.MAX_VALUE;
        for (ICombatEntity e : Game.world().environment().getCombatEntities()) {
            if (e == this || e.isDead() || e.getTeam() == this.getTeam()) {
                continue;
            }
            double d = getCenter().distance(e.getCenter());
            if (d <= radius && d < bestDist && (!needPerception || canPerceive(e))) {
                best = e;
                bestDist = d;
            }
        }
        return best;
    }

    protected boolean hasValidTarget() {
        return target != null && !target.isDead();
    }

    /** Quay mặt về phía mục tiêu, chỉ trái hoặc phải (sprite 0x72 không có tranh nhìn lên hay xuống). */
    protected void faceTarget() {
        if (!hasValidTarget()) {
            return;
        }
        double dx = target.getCenter().getX() - getCenter().getX();
        if (Math.abs(dx) > 0.5) {   // gần như thẳng đứng: giữ hướng cũ
            faceHorizontal(dx < 0);
        }
    }

    public void faceHorizontal(boolean left) {
        facingLeft = left;
        setFacingDirection(left ? Direction.LEFT : Direction.RIGHT);   // thêm dòng này
        Point2D me = getCenter();
        Point2D ahead = new Point2D.Double(me.getX() + (left ? -10 : 10), me.getY());
        setAngle(GeometricUtilities.calcRotationAngleInDegrees(me, ahead));
    }

    public boolean isFacingLeft() {
        return facingLeft;
    }

    public void setPatrolRadius(double patrolRadius) { this.patrolRadius = patrolRadius; }

    /** Ngừng đi tuần ngay (dùng khi quái chuyển sang trạng thái khác). */
    protected void stopPatrol() {
        idleSpot = null;
    }

    /**
     * Quái mặc định đứng yên khi không nhìn thấy mục tiêu (không tự đi tuần tra).
     */
    protected boolean usesBaseIdlePatrol() {
        return false;
    }

    /** Boss ghi đè trả về true để luôn nhìn thấy người chơi trên toàn màn. */
    protected boolean alwaysSeesTarget() {
        return false;
    }

    /** Cho phép lớp con (như RangedEnemy) giữ mục tiêu tạm thời trong pha mất dấu trước khi SEARCH. */
    protected boolean retainsOutOfSightTarget() {
        return false;
    }

    // =====================================================================
    //  Di chuyển
    // =====================================================================

    /**
     * Di chuyển hướng về phía một tọa độ.
     */
    public void moveTowards(Point2D destination) {
        stepToward(destination, moveSpeed);
    }

    protected void stepToward(Point2D destination, double pixelsPerSecond) {
        if (destination == null || tickSeconds <= 0) {
            return;
        }
        Point2D c = getCenter();
        double dx = destination.getX() - c.getX();
        double dy = destination.getY() - c.getY();
        double len = Math.hypot(dx, dy);
        if (len < 1e-6) {
            return;
        }

        double step = Math.min(len, pixelsPerSecond * tickSeconds);
        moveByAi(dx / len * step, dy / len * step);

        emitDust(dx / len, dy / len);
    }

    /** Di chuyển theo AI: tránh tường, hố và bẫy sàn. */
    protected void moveByAi(double dx, double dy) {
        moveByInternal(dx, dy, true);
    }

    /** Di chuyển một đoạn (dx, dy), tôn trọng tường và trượt dọc tường khi bị chặn. */
    protected void moveBy(double dx, double dy) {
        moveByInternal(dx, dy, false);
    }

    private void moveByInternal(double dx, double dy, boolean avoidHazards) {
        int steps = avoidHazards
                ? Math.max(1, (int) Math.ceil(Math.max(Math.abs(dx), Math.abs(dy)) / 2.5))
                : 1;
        double stepX = dx / steps;
        double stepY = dy / steps;
        double prevX = getX();
        double prevY = getY();
        for (int i = 0; i < steps; i++) {
            double curX = getX();
            double curY = getY();
            double nx = curX + stepX;
            double ny = curY + stepY;
            if (canOccupyInternal(nx, ny, avoidHazards)) {
                setLocation(nx, ny);
            } else if (Math.abs(stepX) > 1e-4 && canOccupyInternal(nx, curY, avoidHazards)) {      // trượt dọc theo tường/bẫy
                setLocation(nx, curY);
            } else if (Math.abs(stepY) > 1e-4 && canOccupyInternal(curX, ny, avoidHazards)) {
                setLocation(curX, ny);
            } else if (!tryCornerNudge(curX, curY, stepX, stepY, avoidHazards)) {
                break;
            }
        }
        if (Math.hypot(getX() - prevX, getY() - prevY) > 1e-4) {
            onMovedByStep();
        }
    }

    /** Khi vướng mép góc tường/object lúc đi gần như song song trục X hoặc Y, lách nhẹ vuông góc để trượt qua góc. */
    private boolean tryCornerNudge(double curX, double curY, double stepX, double stepY, boolean avoidHazards) {
        double ax = Math.abs(stepX);
        double ay = Math.abs(stepY);
        double nudge = Math.min(1.5, Math.max(ax, ay));
        if (nudge < 0.05) {
            return false;
        }
        if (ax >= ay) {
            double[] signs = (stepY >= 0) ? new double[] {1.0, -1.0} : new double[] {-1.0, 1.0};
            for (double s : signs) {
                double ty = curY + s * nudge;
                if (canOccupyInternal(curX + stepX, ty, avoidHazards)) {
                    setLocation(curX + stepX, ty);
                    return true;
                }
                if (canOccupyInternal(curX, ty, avoidHazards)) {
                    setLocation(curX, ty);
                    return true;
                }
            }
        } else {
            double[] signs = (stepX >= 0) ? new double[] {1.0, -1.0} : new double[] {-1.0, 1.0};
            for (double s : signs) {
                double tx = curX + s * nudge;
                if (canOccupyInternal(tx, curY + stepY, avoidHazards)) {
                    setLocation(tx, curY + stepY);
                    return true;
                }
                if (canOccupyInternal(tx, curY, avoidHazards)) {
                    setLocation(tx, curY);
                    return true;
                }
            }
        }
        return false;
    }

    /** Hook thông báo thực thể thực sự có dịch chuyển vị trí trong tick hiện tại. */
    protected void onMovedByStep() {
    }

    private void stepTowardFeet(Point2D feetDestination, double pixelsPerSecond) {
        if (tickSeconds <= 0) {
            return;
        }
        Point2D me = feetCenter();
        double dx = feetDestination.getX() - me.getX();
        double dy = feetDestination.getY() - me.getY();
        double len = Math.hypot(dx, dy);
        if (len < 1e-6) {
            return;
        }
        double step = Math.min(len, pixelsPerSecond * tickSeconds);
        moveByAi(dx / len * step, dy / len * step);

        emitDust(dx / len, dy / len);
    }

    /**
     * Hook va chạm: trả về false nếu quái đặt tại (x, y) sẽ đè lên tường.
     * Dùng hộp chân của quái so với các hộp va chạm của phòng hiện tại (RoomData).
     */
    protected boolean canOccupy(double x, double y) {
        RoomData room = RoomData.current();
        return room == null || !room.blocks(footprintAt(x, y));
    }

    /** Kiểm tra vị trí (x, y) vừa không chạm tường vừa không bước vào hố/bẫy sàn. */
    protected boolean canOccupySafely(double x, double y) {
        if (!canOccupy(x, y)) {
            return false;
        }
        RoomData room = RoomData.current();
        if (room == null) {
            return true;
        }
        Rectangle2D nextFoot = footprintAt(x, y);
        if (!room.isHazard(nextFoot)) {
            return true;
        }
        Rectangle2D curFoot = footprintAt(getX(), getY());
        if (!room.isHazard(curFoot)) {
            return false;
        }
        // Nếu chẳng may đang chạm mép bẫy/hố thì chỉ cho phép dịch chuyển làm giảm phần giao nhau (thoát ra ngoài)
        return hazardOverlapArea(room, nextFoot) < hazardOverlapArea(room, curFoot) - 1e-4;
    }

    private static double hazardOverlapArea(RoomData room, Rectangle2D foot) {
        double area = 0.0;
        for (Rectangle2D pit : room.getPits()) {
            Rectangle2D inter = foot.createIntersection(pit);
            if (!inter.isEmpty()) {
                area += inter.getWidth() * inter.getHeight();
            }
        }
        for (Rectangle2D trap : room.getTraps()) {
            Rectangle2D inter = foot.createIntersection(trap);
            if (!inter.isEmpty()) {
                area += inter.getWidth() * inter.getHeight();
            }
        }
        return area;
    }

    /**
     * Tìm vị trí chân an toàn gần (originX, originY) để triệu hồi đệ tử:
     * không chạm tường, không ra ngoài map, không đè lên hố/bẫy sàn.
     *
     * @return tọa độ tâm chân hợp lệ, hoặc null nếu không tìm được ô an toàn
     */
    public static Point2D findSafeSummonFeet(
            double originX, double originY,
            double footW, double footH,
            double minRadius, double maxRadius, double pad
    ) {
        RoomData room = RoomData.current();
        if (room == null) {
            return new Point2D.Double(originX, originY);
        }
        double startAng = ThreadLocalRandom.current().nextDouble(0.0, Math.PI * 2.0);
        int angleCount = 16;

        // Ưu tiên vị trí có đường đi an toàn nối thẳng từ người triệu hồi
        for (double r = Math.max(8.0, minRadius); r <= maxRadius; r += 8.0) {
            for (int i = 0; i < angleCount; i++) {
                double ang = startAng + (2.0 * Math.PI * i) / angleCount;
                double cx = originX + Math.cos(ang) * r;
                double cy = originY + Math.sin(ang) * r;
                Rectangle2D box = new Rectangle2D.Double(
                        cx - footW / 2.0 - pad, cy - footH / 2.0 - pad,
                        footW + pad * 2.0, footH + pad * 2.0);
                if (!room.isHazardOrBlocked(box) && room.isSafePath(originX, originY, cx, cy, footW, footH)) {
                    return new Point2D.Double(cx, cy);
                }
            }
        }

        // Dự phòng: cho phép vị trí không cần isSafePath (vẫn tuyệt đối cấm tường/hố/bẫy)
        for (double r = Math.max(8.0, minRadius); r <= maxRadius + 16.0; r += 8.0) {
            for (int i = 0; i < angleCount; i++) {
                double ang = startAng + (2.0 * Math.PI * i) / angleCount;
                double cx = originX + Math.cos(ang) * r;
                double cy = originY + Math.sin(ang) * r;
                Rectangle2D box = new Rectangle2D.Double(
                        cx - footW / 2.0 - pad, cy - footH / 2.0 - pad,
                        footW + pad * 2.0, footH + pad * 2.0);
                if (!room.isHazardOrBlocked(box)) {
                    return new Point2D.Double(cx, cy);
                }
            }
        }

        Rectangle2D selfBox = new Rectangle2D.Double(
                originX - footW / 2.0 - pad, originY - footH / 2.0 - pad,
                footW + pad * 2.0, footH + pad * 2.0);
        return !room.isHazardOrBlocked(selfBox) ? new Point2D.Double(originX, originY) : null;
    }

    private boolean canOccupyInternal(double x, double y, boolean avoidHazards) {
        return avoidHazards ? canOccupySafely(x, y) : canOccupy(x, y);
    }

    /**
     *  hiệu ứng bụi khi quái di chuyển
     */
    private long lastDustTime = 0;

    private void emitDust(double dirX, double dirY) {
        long now = Game.time().sinceGameStart();
        if (now - lastDustTime < 140) {
            return;
        }
        lastDustTime = now;
        Point2D f = feetCenter();
        EnemyFx.dust(f.getX(), f.getY() + footHeight / 2.0, dirX, dirY);
    }

    /** Tuần tra lãnh thổ quanh nhà: đi tới một điểm trong bán kính, đứng nghỉ, rồi chọn điểm khác. */
    protected void idleBehavior(long now) {
        RoomData room = RoomData.current();   // có thể null (đấu trường chưa có RoomData): coi như không có tường
        if (home == null || patrolRadius <= 0) {
            return;
        }
        ThreadLocalRandom r = ThreadLocalRandom.current();
        if (idleNextActionAt == 0) {
            idleNextActionAt = now + 500 + r.nextInt(1500);   // chặng đầu tiên bắt đầu sớm
        }

        double speed = moveSpeed * PATROL_SPEED_SCALE;
        Point2D me = getFeetCenter();

        // Đang ở xa lãnh thổ (vừa đuổi theo ai xa nhà): đi về trước rồi mới tuần tra
        if (idleSpot == null && me.distance(home) > patrolRadius * 1.5) {
            moveToPoint(home, speed * 1.4, 4, true);
            return;
        }

        if (idleSpot != null) {
            boolean arrived = moveToPoint(idleSpot, speed, 2, true);
            if (arrived || now > idleSpotDeadline) {
                idleSpot = null;
                idleNextActionAt = now + 1500 + r.nextInt(2500);   // nghỉ rồi đi tiếp
                if (arrived) {
                    faceHorizontal(r.nextBoolean());               // tới nơi thì nhìn quanh một chút
                }
            }
            return;
        }
        if (now < idleNextActionAt) {
            return;
        }

        if (r.nextInt(100) < 20) {   // thỉnh thoảng chỉ đứng nhìn hướng khác
            faceHorizontal(r.nextBoolean());
            idleNextActionAt = now + 1500 + r.nextInt(2500);
            return;
        }

        // Chọn điểm tự do (không tường, không bẫy/hố) trong lãnh thổ mà đi thẳng tới được
        for (int attempt = 0; attempt < 8; attempt++) {
            double angle = r.nextDouble(0, Math.PI * 2);
            double dist = PATROL_MIN_STEP + r.nextDouble() * (patrolRadius - PATROL_MIN_STEP);
            Point2D p = new Point2D.Double(home.getX() + Math.cos(angle) * dist, home.getY() + Math.sin(angle) * dist);
            boolean free = room == null || !room.isHazardOrBlocked(new Rectangle2D.Double(
                    p.getX() - footWidth / 2, p.getY() - footHeight / 2, footWidth, footHeight));
            boolean reachable = room == null
                    || room.isSafePath(me.getX(), me.getY(), p.getX(), p.getY(), footWidth, footHeight);
            if (free && reachable) {
                idleSpot = p;
                double travelMs = me.distance(p) / Math.max(1, speed) * 1000;
                idleSpotDeadline = now + (long) (travelMs * 1.5) + 1000;   // quá hạn thì bỏ, phòng kẹt vật cản
                return;
            }
        }
        idleNextActionAt = now + 1500;   // không chọn được điểm nào: thử lại sau
    }

    // =====================================================================
    //  Feetbox, tầm nhìn
    // =====================================================================

    /** Tâm hộp chân của quái (toạ độ mà bản đồ khoảng cách dùng). */
    protected Point2D feetCenter() {
        return new Point2D.Double(getX() + getWidth() / 2.0, getY() + getHeight() - footHeight / 2.0);
    }

    /**
     * Tâm hộp chân của mục tiêu. Giả định mục tiêu có cùng kích thước thực thể với quái
     * (đúng với TestDummy; cần chỉnh nếu Player của nhóm có kích thước khác).
     */
    protected Point2D targetFeet() {
        Point2D c = target.getCenter();
        return new Point2D.Double(c.getX(), c.getY() + (getHeight() - footHeight) / 2.0);
    }

    /** Không có tường/cửa chắn giữa tâm quái và tâm mục tiêu. */
    protected boolean hasAttackLine() {
        if (!hasValidTarget()) {
            return true;
        }
        Point2D me = getCenter();
        Point2D goal = target.getCenter();
        return WallRayHelper.hasLineOfSight(me.getX(), me.getY(), goal.getX(), goal.getY());
    }

    /** [GĐ2] Hộp chân của quái nếu thực thể đặt tại góc trên trái (x, y). */
    private Rectangle2D footprintAt(double x, double y) {
        return new Rectangle2D.Double(
                x + (getWidth() - footWidth) / 2.0,
                y + getHeight() - footHeight,
                footWidth, footHeight);
    }

    /** [GĐ2] Kích thước hộp chân; nên khớp với @CollisionInfo của lớp quái. */
    public void setFootprint(double width, double height) {
        this.footWidth = width;
        this.footHeight = height;
    }

    /** [GĐ2] Đặt quái sao cho TÂM hộp chân nằm đúng tại (px, py), như điểm spawn trong Tiled. */
    public void placeFeetAt(double px, double py) {
        setLocation(px - getWidth() / 2.0, py - getHeight() + footHeight / 2.0);
        home = new Point2D.Double(px, py);
    }

    /**
     * Có nhìn thấy thực thể e không: nằm trong detectionRange và không bị tường/cửa chắn.
     * Boss (alwaysSeesTarget == true) luôn nhìn thấy mục tiêu trên toàn màn.
     */
    protected boolean canPerceive(ICombatEntity e) {
        return canPerceive(e, 1.0);
    }

    /** rangeScale > 1 để nới tầm nhìn cho quái đang bám theo (chống chập chờn ở ranh giới). */
    protected boolean canPerceive(ICombatEntity e, double rangeScale) {
        if (e == null || e.isDead()) {
            return false;
        }
        if (alwaysSeesTarget()) {
            return true;
        }
        Point2D me = getCenter();
        Point2D c = e.getCenter();
        double d = me.distance(c);
        if (d > detectionRange * rangeScale) {
            return false;
        }
        return WallRayHelper.hasLineOfSight(me.getX(), me.getY(), c.getX(), c.getY());
    }

    // =====================================================================
    // Đuổi, tách
    // =====================================================================

    /** Bước đuổi theo: đi thẳng nếu thông, vòng theo bản đồ khoảng cách nếu bị vật cản chắn. */
    /**
     * Đi tới một điểm (toạ độ tâm chân): đi thẳng nếu thông, vòng theo PathField nếu bị vật cản chắn.
     * faceMove: quay mặt theo hướng đi (dùng khi không nhìn mục tiêu, vd tìm kiếm hoặc quay về).
     *
     * @return true nếu đã tới trong bán kính arriveRadius
     */
    protected boolean moveToPoint(Point2D goalFeet, double pixelsPerSecond, double arriveRadius, boolean faceMove) {
        Point2D me = feetCenter();
        if (me.distance(goalFeet) <= arriveRadius) {
            return true;
        }
        Point2D next = goalFeet;
        RoomData room = RoomData.current();
        if (room != null && !room.isSafePath(me.getX(), me.getY(), goalFeet.getX(), goalFeet.getY(), footWidth, footHeight)) {
            Point2D waypoint = PathField.toward(room, goalFeet, footWidth, footHeight).nextWaypoint(me);
            if (waypoint != null) {
                next = waypoint;
            }
        }
        if (faceMove && Math.abs(next.getX() - me.getX()) > 0.5) {
            faceHorizontal(next.getX() < me.getX());
        }
        stepTowardFeet(next, pixelsPerSecond);
        return false;
    }

    protected void chaseStep() {
        faceTarget();
        moveToPoint(targetFeet(), moveSpeed, 0, false);
    }

    /**
     * Đẩy nhẹ quái ra khỏi các thực thể khác (quái khác, người chơi) đang đè lên nó.
     * Chỉ đẩy chính quái này; mỗi bên tự đẩy mình nên hai quái chồng nhau sẽ tách ra đối xứng.
     */
    protected void applySeparation() {
        if (!canBeSeparated() || tickSeconds <= 0 || Game.world().environment() == null) {
            return;
        }
        Point2D me = getCenter();
        double pushX = 0;
        double pushY = 0;
        for (ICombatEntity other : Game.world().environment().getCombatEntities()) {
            if (other == this || other.isDead()) {
                continue;
            }
            Point2D c = other.getCenter();
            double dx = me.getX() - c.getX();
            double dy = me.getY() - c.getY();
            double d = Math.hypot(dx, dy);
            if (d >= SEPARATION_RADIUS) {
                continue;
            }
            if (d < 1e-3) {   // trùng khít: mỗi thực thể tự chọn một hướng riêng để cùng tách ra
                double angle = Math.toRadians(Math.abs(System.identityHashCode(this) % 360));
                dx = Math.cos(angle);
                dy = Math.sin(angle);
                d = 1;
            }
            double weight = (SEPARATION_RADIUS - d) / SEPARATION_RADIUS;   // càng gần càng mạnh
            pushX += dx / d * weight;
            pushY += dy / d * weight;
        }
        double len = Math.hypot(pushX, pushY);
        if (len < 1e-6) {
            return;
        }
        double step = SEPARATION_SPEED * tickSeconds * Math.min(1.0, len);
        moveByAi(pushX / len * step, pushY / len * step);
    }

    // =====================================================================
    // Phản ứng chịu đòn
    // =====================================================================

    /** So máu với lần trước: giảm nghĩa là vừa bị đánh (bắt được mọi nguồn sát thương). */
    private void detectDamage(long now) {
        int hp = getHitPoints().getModifiedValue();
        if (hp < lastKnownHp) {
            int lost = lastKnownHp - hp;
            lastKnownHp = hp;
            if (hp > 0) {            // hết máu thì để die() xử lý
                onDamaged(lost, now);
            }
        } else {
            lastKnownHp = hp;        // hồi máu thì cập nhật mốc
        }
    }

    /** Bắt đầu một đợt đẩy lùi: ra xa kẻ đánh (mục tiêu hiện tại). Không có mục tiêu thì không đẩy. */
    protected void beginKnockback(long now, double distance) {
        knockbackDirX = 0;
        knockbackDirY = 0;
        if (hasValidTarget()) {
            Point2D me = getCenter();
            Point2D from = target.getCenter();
            double dx = me.getX() - from.getX();
            double dy = me.getY() - from.getY();
            double len = Math.hypot(dx, dy);
            if (len > 1e-6) {
                knockbackDirX = dx / len;
                knockbackDirY = dy / len;
            } else {
                knockbackDirX = 1;   // chồng khít nhau: đẩy sang phải
            }
        }
        knockbackBeginTime = now;
        knockbackActiveDistance = distance;
        knockbackAppliedDist = 0;
    }

    /**
     * Áp dụng đợt đẩy lùi theo từng bước nhỏ (giảm tốc dần), cộng dồn lên vị trí hiện tại
     * nên chạy song song được với chuyển động khác mà không giật về chỗ cũ.
     */
    private void applyKnockback(long now) {
        if (knockbackActiveDistance <= 0 || knockbackMs <= 0) {
            return;
        }
        double t = Math.min(1.0, (double) (now - knockbackBeginTime) / knockbackMs);
        double eased = 1.0 - (1.0 - t) * (1.0 - t);
        double delta = knockbackActiveDistance * eased - knockbackAppliedDist;
        if (delta > 0) {
            moveByAi(knockbackDirX * delta, knockbackDirY * delta);
            knockbackAppliedDist += delta;
        }
        if (t >= 1.0) {
            knockbackActiveDistance = 0;   // xong đợt đẩy
        }
    }

    /** Giữ tương thích chữ ký nếu có lớp ngoài gọi; quái hiện chủ động né hoàn toàn bẫy và hố. */
    public void bounceOutOfTrap(double trapCenterX, double trapCenterY) {
    }

    /** Hook cho lớp con (ví dụ Boss ngắt đòn lao khi vướng bẫy). */
    protected void onTrapBounce(long now) {
    }

    // =====================================================================
    //   Dead
    // =====================================================================

    /** Hoãn tới tick sau để không gỡ quái ngay giữa lúc engine còn đang xử lý đòn đánh. */
    private void scheduleDeath() {
        if (deathScheduled) {
            return;
        }
        deathScheduled = true;
        Game.loop().perform(1, this::handleDeath);
    }

    private void handleDeath() {
        target = null;
        onDeathStart();
        if (playAction("death", DEATH_ANIM_MS, 3)) {
            Game.loop().perform(DEATH_BURST_AT_MS, this::finishDeath);   // đợi quái đổ gục rồi mới tan
        } else {
            finishDeath();   // không có sheet "death": tan ngay như trước
        }
    }

    protected String getSpriteName() {
        return spriteName;
    }

    private void finishDeath() {
        onDeath();
        Game.loop().detach(this);
        if (Game.world().environment() != null) {
            Game.world().environment().remove(this);
        }
    }

    /**
     * [GĐ11] Phát một animation hành động chạy đúng một lần (lấy đà, chém, bị đánh...).
     * Sheet phải đặt tên <prefix>-<action>-<left|right>.png và đã được nạp bằng Resources.spritesheets().load.
     * Animation không lặp nên engine không chèn idle/move vào giữa; chạy xong engine tự quay về idle/move.
     * Thiếu sheet thì bỏ qua êm, quái vẫn hoạt động bình thường.
     *
     * @param totalMs tổng thời gian của animation
     * @param frames  số frame trong sheet
     */
    public boolean playAction(String action, int totalMs, int frames) {
        String sheet = spriteName + "-" + action + "-"
                + (facingLeft ? "left" : "right") + ".png";

        Animation anim = actionAnimations.get(sheet);

        if (anim == null) {
            if (Resources.spritesheets().get(sheet) == null) {
                return false;
            }

            int[] durations = new int[frames];
            Arrays.fill(durations, 100);

            anim = new Animation(sheet, false, false, durations);
            animations().add(anim);
            actionAnimations.put(sheet, anim);
        }

        return true;
    }

    /**
     * Khởi tạo quái vật với các thuộc tính cơ bản.
     *
     * @param spritePrefix    Tên tiền tố của sprite animation (ví dụ: "goblin", "skeleton")
     * @param maxHealth       Máu tối đa
     * @param damage          Sát thương gây ra
     * @param speed           Tốc độ di chuyển
     * @param attackRange     Tầm đánh
     * @param detectionRange  Tầm phát hiện người chơi
     * @param cooldownMs      Thời gian hồi chiêu đòn đánh (ms)
     */
    public Enemy(String spritePrefix, int maxHealth, int damage, float speed,
                 double attackRange, double detectionRange, long cooldownMs) {
        super(spritePrefix);

        this.spriteName = spritePrefix;
        this.damage = damage;
        this.lastKnownHp = maxHealth;
        this.attackRange = attackRange;
        this.detectionRange = detectionRange;
        this.attackCooldownMs = cooldownMs;
        this.lastAttackTime = -cooldownMs;

        // Cấu hình Creature trong LITIengine
        this.setScaling(true);
        this.setVelocity(speed);
        this.moveSpeed = speed;
        this.getHitPoints().setMax(maxHealth);
        this.getHitPoints().setValue(maxHealth);
        this.setIndestructible(false);

        // Mặc định gán Team cho Enemy (ví dụ: 2 = Quái, 1 = Player)
        this.setTeam(TEAM_ENEMY);

        // Đăng ký nhận vòng lặp cập nhật từ Game Loop
        Game.loop().attach(this);
    }

    /**
     * Vòng lặp cập nhật mỗi frame của quái.
     */
    @Override
    public void update() {
        if (isDead()) {
            scheduleDeath();   // xử lý cái chết đúng một lần, dù engine gọi die() lúc nào
            return;
        }

        EnemyFx.ensureRegistered();

        long now = Game.time().sinceGameStart();

        if (home == null) {
            home = feetCenter();   // chưa được đặt bằng placeFeetAt thì lấy chỗ đang đứng
        }

        tickSeconds = lastTickTime == 0 ? 0 : Math.min(50, Math.max(0, now - lastTickTime)) / 1000.0;
        lastTickTime = now;
        refreshTarget(now);
        detectDamage(now);     // mất máu -> gọi onDamaged
        applyKnockback(now);   // đẩy lùi chạy độc lập với trạng thái

        updateAI();            // logic riêng của từng loại quái

        if (usesBaseIdlePatrol() && !hasValidTarget()) {
            idleBehavior(now);   // chưa có mục tiêu: đi tuần quanh nhà
        }

        applySeparation();     // tách khỏi quái khác và người chơi
    }

    /**
     * Logic trí tuệ nhân tạo (AI) và cách thức di chuyển:
     * - Quái cận chiến: Tiếp cận mục tiêu (áp sát).
     * - Quái đánh xa: Giữ cự ly an toàn (kiting/thả diều).
     */
    protected abstract void updateAI();

    /**
     * Hành vi tấn công mục tiêu (Tính đa hình - Polymorphism):
     * - Quái cận chiến: Gây sát thương trực tiếp lên hitbox mục tiêu.
     * - Quái đánh xa: Bắn đạn/phép (Projectile) về phía mục tiêu.
     *
     * @param target Mục tiêu bị tấn công (thường là Player)
     */
    public abstract void attack(ICombatEntity target);

    /**
     * Kiểm tra xem quái có đủ điều kiện để tấn công hay không (đã hồi chiêu xong chưa).
     */
    public boolean canAttack() {
        if (isDead()) {
            return false;
        }
        long now = Game.time().sinceGameStart();
        return (now - lastAttackTime) >= attackCooldownMs;
    }

    /**
     * Đánh dấu vừa thực hiện tấn công để bắt đầu tính hồi chiêu.
     */
    protected void recordAttack() {
        this.lastAttackTime = Game.time().sinceGameStart();
    }

    /**
     * Kiểm tra mục tiêu có nằm trong một bán kính khoảng cách nhất định hay không.
     */
    public boolean isInRange(ICombatEntity target, double range) {
        if (target == null) {
            return false;
        }
        return this.getCenter().distance(target.getCenter()) <= range;
    }

    /**
     * Kiểm tra mục tiêu đã vào tầm tấn công (attackRange) chưa.
     */
    public boolean isInAttackRange(ICombatEntity target) {
        return isInRange(target, this.attackRange);
    }

    /**
     * Kiểm tra mục tiêu đã vào tầm phát hiện (detectionRange) chưa.
     */
    public boolean isInDetectionRange(ICombatEntity target) {
        return isInRange(target, this.detectionRange);
    }

    /**
     * Nhận sát thương và tự động kích hoạt chết nếu hết máu.
     */
    public void takeDamage(int amount) {
        if (isDead()) {
            return;
        }
        this.hit(amount);
    }

    /**
     * Xử lý khi quái chết: hủy đăng ký khỏi game loop.
     */
    @Override
    public void die() {
        super.die();
        scheduleDeath();
    }

    /** Có được đổi mục tiêu lúc này không (vd quái cận chiến không đổi giữa lúc ra đòn). */
    protected boolean canRetarget() {
        return true;
    }

    /** Có được đẩy tách khỏi thực thể khác lúc này không. */
    protected boolean canBeSeparated() {
        return true;
    }


    // --- Các phương thức lấy thông tin (Getter & Setter) ---
    public int getCurrentHealth() {
        return this.getHitPoints().getModifiedValue();
    }

    public int getMaxHealth() {
        return this.getHitPoints().getMax();
    }

    public int getDamage() {
        return damage;
    }

    public void setDamage(int damage) {
        this.damage = damage;
    }

    /** Điều chỉnh máu tối đa và sát thương theo quy mô màn chơi mà không kích hoạt nháy thương. */
    public void scaleForMap(int newMaxHp, int newDamage) {
        int safeHp = Math.max(1, newMaxHp);
        this.getHitPoints().setMax(safeHp);
        this.getHitPoints().setValue(safeHp);
        this.lastKnownHp = safeHp;
        this.damage = Math.max(1, newDamage);
    }

    /** Tăng tốc độ di chuyển và giảm hồi chiêu nhẹ theo độ khó các màn sau. */
    public void scaleMoveAndAttack(double speedMult, double cooldownScale) {
        if (speedMult > 0.01 && Math.abs(speedMult - 1.0) > 0.001) {
            this.moveSpeed = (float) Math.max(8.0, this.moveSpeed * speedMult);
            this.setVelocity(this.moveSpeed);
        }
        if (cooldownScale > 0.01 && Math.abs(cooldownScale - 1.0) > 0.001) {
            this.attackCooldownMs = Math.max(400L, Math.round(this.attackCooldownMs * cooldownScale));
        }
    }

    public double getAttackRange() {
        return attackRange;
    }

    public void setAttackRange(double attackRange) {
        this.attackRange = attackRange;
    }

    public double getDetectionRange() {
        return detectionRange;
    }

    public void setDetectionRange(double detectionRange) {
        this.detectionRange = detectionRange;
    }

    public long getAttackCooldownMs() {
        return attackCooldownMs;
    }

    public void setAttackCooldownMs(long attackCooldownMs) {
        this.attackCooldownMs = attackCooldownMs;
    }

    public ICombatEntity getTarget() {
        return target;
    }

    public Point2D getFeetCenter() { return feetCenter(); }
    public Rectangle2D getFootBox() { return footprintAt(getX(), getY()); }
    public double getFootWidth() { return footWidth; }
    public double getFootHeight() { return footHeight; }

    /** Gán mục tiêu thủ công (ví dụ ép quái nhắm vào Player). */
    public void setTarget(ICombatEntity target) {
        this.target = target;
    }

    public void setType(MonsterType type) { this.type = type; }

    public MonsterType getType() { return type; }

    public void setKnockbackMs(long knockbackMs) { this.knockbackMs = knockbackMs; }
    public void setKnockbackDistance(double knockbackDistance) { this.knockbackDistance = knockbackDistance; }

    public void setHearingRange(double hearingRange) { this.hearingRange = hearingRange; }

    /**  Vừa bị đánh (kể cả khi không bị choáng): nháy trắng, âm thanh trúng đòn. */
    protected void onHurt(int amount) {
        if (type == null) {
            return;
        }
        SpriteFlashVfx.flash(this, type.getFlashImagePath(), FLASH_MS);

        // Tia lửa văng ra xa kẻ đánh
        Point2D me = getCenter();
        double dx = 0;
        double dy = 0;
        if (hasValidTarget()) {
            dx = me.getX() - target.getCenter().getX();
            dy = me.getY() - target.getCenter().getY();
            double len = Math.hypot(dx, dy);
            if (len > 1e-6) {
                dx /= len;
                dy /= len;
            }
        }
        EnemyFx.sparks(me.getX(), me.getY(), dx, dy, type.getFaction().getEffectColor(), 6);
    }

    /**  Quái vừa chết (gọi một lần, trước khi gỡ khỏi màn chơi): hiệu ứng, âm thanh, rơi đồ. */
    protected void onDeath() {
        if (type != null) {   // [GĐ5]
            SpriteFlashVfx.burst(this, type.getSpritePrefix(), type.getFaction().getEffectColor());
        }
        ManaOrbEntity.tryDropFrom(this);
    }

    protected void onDeathStart() {
    }

    /** Vừa mất máu. Mặc định: nháy trắng và đẩy lùi. Lớp con ghi đè nếu cần thêm (vd choáng, ngắt đòn). */
    protected void onDamaged(int amount, long now) {
        onHurt(amount);
        beginKnockback(now, knockbackDistance);
    }
}
