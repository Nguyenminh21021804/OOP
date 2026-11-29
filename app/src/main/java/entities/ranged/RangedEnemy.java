package entities.ranged;

import de.gurkenlabs.litiengine.Direction;
import de.gurkenlabs.litiengine.Game;
import de.gurkenlabs.litiengine.entities.ICombatEntity;
import de.gurkenlabs.litiengine.graphics.Spritesheet;
import de.gurkenlabs.litiengine.graphics.animation.Animation;
import de.gurkenlabs.litiengine.graphics.animation.AnimationController;
import de.gurkenlabs.litiengine.resources.Resources;
import entities.Enemy;
import entities.MonsterType;
import entities.WallRayHelper;
import level.RoomData;

import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;

/**
 * RangedEnemy — Lớp cơ sở cho toàn bộ quái đánh xa.
 *
 * Hỗ trợ đầy đủ máy trạng thái:
 *  - IDLE: đứng yên khi không nhìn thấy mục tiêu
 *  - COMBAT: giữ khoảng cách an toàn (safeDistance .. attackRange), tìm vị trí bắn khi bị tường chắn,
 *            di chuyển ngang linh hoạt (strafe), khựng lại lấy đà và phóng đạn
 *  - SEARCH: mất dấu mục tiêu -> đi tới vị trí thấy lần cuối để tìm lại
 *  - RETURN: tìm không thấy -> quay về vị trí ban đầu rồi đứng yên
 *  - STUNNED: bị trúng đòn -> nháy/hoạt ảnh hurt, đẩy lùi, ngắt chiêu đang gồng
 */
public abstract class RangedEnemy extends Enemy {

    public enum State {
        IDLE,
        COMBAT,
        SEARCH,
        RETURN,
        STUNNED
    }

    /** Khoảng cách an toàn tối thiểu — nếu mục tiêu đến gần hơn, kẻ địch sẽ chạy lùi */
    protected double safeDistance;

    /** Tốc độ đạn (pixel/giây) */
    protected double projectileSpeed;

    // === Máy trạng thái Ranged ===
    protected State state = State.IDLE;
    private long stateStartTime = 0;
    private long lastSeenTime = 0;
    private Point2D lastSeenFeet;
    private long loseSightMs = 600;
    private long searchMs = 2600;

    // === Chịu đòn / Choáng / Ngắt chiêu ===
    protected long hitStunMs = 240;
    protected long stunImmunityMs = 450;
    private long stunImmuneUntil = 0;
    private long hurtAnimUntil = 0;
    private static final long HURT_ANIM_MS = 220;

    // === Cơ chế di chuyển trái - phải (strafe) & tìm góc bắn ===
    protected int strafeDirection = 1;
    protected long lastStrafeSwitchTime = 0;
    protected long strafeSwitchIntervalMs = 1400;
    private long lastWallFlipTime = 0;
    private Point2D vantageSpot = null;
    private long vantageSpotUntil = 0;
    protected boolean movingThisTick = false;

    // === Cơ chế khựng lại khi tấn công (Attack Windup & Pause) ===
    protected boolean isAttacking = false;
    protected long attackStartTime = 0;
    protected long attackWindupMs = 120;
    protected long attackPauseTotalMs = 260;
    protected boolean hasFiredInCurrentAttack = false;

    /**
     * Hệ số đổi các chỉ số trong MonsterType (đơn vị đấu trường 1024x576) sang đơn vị của màn đang chạy.
     */
    public static double DISTANCE_SCALE = 1.0;
    public static double SPEED_SCALE = 1.0;

    public RangedEnemy(String spritePrefix, int maxHealth, int damage, float speed,
                       double attackRange, double detectionRange, long cooldownMs,
                       double safeDistance, double projectileSpeed) {
        super(spritePrefix, maxHealth, damage, speed, attackRange, detectionRange, cooldownMs);
        this.safeDistance = safeDistance;
        this.projectileSpeed = projectileSpeed;
        this.setScaling(false);
        this.lastStrafeSwitchTime = (long) (Math.random() * 1000);
    }

    /** Tạo quái đánh xa từ một dòng trong MonsterType. */
    protected RangedEnemy(MonsterType type) {
        this(type.getSpritePrefix(), type.getMaxHealth(), type.getDamage(),
                (float) (type.getSpeed() * SPEED_SCALE),
                type.getAttackRange() * DISTANCE_SCALE, type.getDetectionRange() * DISTANCE_SCALE,
                type.getCooldownMs(),
                type.getRangedProfile().safeDistance * DISTANCE_SCALE,
                type.getRangedProfile().projectileSpeed * SPEED_SCALE);
        setType(type);
        this.attackWindupMs = type.getWindupMs();
        this.attackPauseTotalMs = type.getRecoverMs();
        MonsterType.Size size = type.getSize();
        setSize(size.spriteW, size.spriteH);
        setFootprint(size.footW, size.footH);
        if (usesDefaultRangedAnimations()) {
            registerRangedAnimations(type.getSpritePrefix());
        }
    }

    /** Lớp con tự cài đặt AnimationController riêng (vd Lizard, Shaman) thì trả về false. */
    protected boolean usesDefaultRangedAnimations() {
        return true;
    }

    /** Đăng ký animation idle, walk và hit (nếu có) với quy tắc theo isHurtAnimActive() / isMoving(). */
    protected final void registerRangedAnimations(String prefix) {
        if (this.animations() == null || prefix == null) return;

        Spritesheet idleSheet = Resources.spritesheets().get(prefix + "-idle");
        Spritesheet walkSheet = Resources.spritesheets().get(prefix + "-walk");
        Spritesheet hitSheet = Resources.spritesheets().get(prefix + "-hit");

        if (idleSheet != null) {
            Animation idleRight = new Animation(prefix + "-idle-right", idleSheet, true);
            Animation idleLeft = AnimationController.flippedAnimation(idleRight, prefix + "-idle-left", false);
            this.animations().add(idleRight);
            this.animations().add(idleLeft);
            this.animations().add(new Animation(prefix + "-idle", idleSheet, true));
            this.animations().setDefault(idleRight);
        }

        if (walkSheet != null) {
            Animation walkRight = new Animation(prefix + "-walk-right", walkSheet, true);
            Animation walkLeft = AnimationController.flippedAnimation(walkRight, prefix + "-walk-left", false);
            this.animations().add(walkRight);
            this.animations().add(walkLeft);
            this.animations().add(new Animation(prefix + "-walk", walkSheet, true));
        }

        if (hitSheet != null) {
            Animation hitRight = new Animation(prefix + "-hit-right", hitSheet, false);
            Animation hitLeft = AnimationController.flippedAnimation(hitRight, prefix + "-hit-left", false);
            hitRight.setDurationForAllKeyFrames(110);
            hitLeft.setDurationForAllKeyFrames(110);
            this.animations().add(hitRight);
            this.animations().add(hitLeft);
            this.animations().addRule(
                c -> isHurtAnimActive(),
                c -> isFacingLeft() ? prefix + "-hit-left" : prefix + "-hit-right"
            );
        }

        if (walkSheet != null) {
            this.animations().addRule(
                c -> isMoving(),
                c -> isFacingLeft() ? prefix + "-walk-left" : prefix + "-walk-right"
            );
        }
        if (idleSheet != null) {
            this.animations().addRule(
                c -> !isMoving(),
                c -> isFacingLeft() ? prefix + "-idle-left" : prefix + "-idle-right"
            );
        }
        if (idleSheet != null) {
            this.animations().play(prefix + "-idle-right");
        }
    }

    public boolean isMoving() {
        return movingThisTick && state != State.STUNNED && state != State.IDLE && !isBusyAttacking();
    }

    public boolean isHurtAnimActive() {
        return Game.time().sinceGameStart() < hurtAnimUntil || state == State.STUNNED;
    }

    protected boolean isBusyAttacking() {
        return isAttacking;
    }

    protected double getPanicDistance() {
        return safeDistance;
    }

    @Override
    protected void onMovedByStep() {
        movingThisTick = true;
    }

    @Override
    protected boolean retainsOutOfSightTarget() {
        return state == State.COMBAT;
    }

    @Override
    public boolean canAttack() {
        if (isBusyAttacking() || state == State.STUNNED) {
            return false;
        }
        return super.canAttack();
    }

    @Override
    protected boolean canBeSeparated() {
        return !isBusyAttacking();
    }

    @Override
    protected boolean canRetarget() {
        return !isBusyAttacking() && state != State.STUNNED;
    }

    protected void faceTarget(ICombatEntity target) {
        if (target == null) return;
        double dx = target.getCenter().getX() - getCenter().getX();
        if (Math.abs(dx) > 1.0) {
            faceHorizontal(dx < 0);
        }
    }

    protected void faceMovement(double dx) {
        if (Math.abs(dx) > 0.1) {
            faceHorizontal(dx < 0);
        }
    }

    // ==================== Chịu đòn, Choáng, Ngắt chiêu & Chết ====================

    @Override
    protected void onDamaged(int amount, long now) {
        onHurt(amount);
        hurtAnimUntil = now + HURT_ANIM_MS;

        // Nếu đang ở trạng thái chờ/tìm/về mà bị đánh: quay lại đối đầu nếu nhìn thấy kẻ tấn công
        if (state == State.IDLE || state == State.SEARCH || state == State.RETURN) {
            ICombatEntity attacker = findNearest(detectionRange * 1.35, true);
            if (attacker != null) {
                this.target = attacker;
                this.lastSeenTime = now;
                this.lastSeenFeet = targetFeet();
            }
        }

        boolean immune = now < stunImmuneUntil;
        boolean alreadyStunned = state == State.STUNNED;
        if (!immune && !alreadyStunned) {
            interruptCurrentAttack();
            beginKnockback(now, knockbackDistance);
            changeState(State.STUNNED, now);
        } else {
            beginKnockback(now, knockbackDistance * 0.5);
        }
    }

    /** Hủy chiêu đang gồng/ngắm/niệm chú ngay lập tức khi bị đánh ngắt chiêu hoặc chết. */
    public final void interruptCurrentAttack() {
        boolean interrupted = isAttacking && !hasFiredInCurrentAttack;
        this.isAttacking = false;
        this.hasFiredInCurrentAttack = false;
        onAttackInterrupted(interrupted);
    }

    /** Hook cho lớp con (Lizard, Shaman) dọn trạng thái ngắm/niệm chú khi bị ngắt chiêu. */
    protected void onAttackInterrupted(boolean duringWindup) {
    }

    /** Hook chạy khi bắt đầu pha khựng lấy đà tung đòn (trước attackWindupMs). */
    protected void onAttackWindupStart(ICombatEntity target, long now) {
    }

    /** Hook chạy mỗi tick trong khi đang lấy đà / khựng tấn công. */
    protected void onAttackWindupTick(ICombatEntity target, long elapsed) {
    }

    /** Hook chạy khi kết thúc hoàn toàn chu kỳ tấn công (sau attackPauseTotalMs). */
    protected void onAttackFinished() {
    }

    @Override
    protected void onDeathStart() {
        interruptCurrentAttack();
        target = null;
        movingThisTick = false;
        state = State.IDLE;
    }

    @Override
    protected void onHurt(int amount) {
        super.onHurt(amount);
        playAction("hit", (int) HURT_ANIM_MS, 2);
    }

    // ==================== Máy trạng thái AI chính ====================

    @Override
    protected void updateAI() {
        movingThisTick = false;
        long now = Game.time().sinceGameStart();

        switch (state) {
            case STUNNED:
                updateStunned(now);
                break;
            case IDLE:
                updateIdle(now);
                break;
            case COMBAT:
                updateCombat(now);
                break;
            case SEARCH:
                updateSearch(now);
                break;
            case RETURN:
                updateReturn(now);
                break;
        }
    }

    private void updateStunned(long now) {
        if (now - stateStartTime >= hitStunMs) {
            stunImmuneUntil = now + stunImmunityMs;
            if (hasValidTarget() && canPerceive(target, 1.2)) {
                lastSeenTime = now;
                lastSeenFeet = targetFeet();
                changeState(State.COMBAT, now);
            } else if (lastSeenFeet != null) {
                changeState(State.SEARCH, now);
            } else {
                changeState(State.IDLE, now);
            }
        }
    }

    private void updateIdle(long now) {
        if (hasValidTarget() && canPerceive(target)) {
            lastSeenTime = now;
            lastSeenFeet = targetFeet();
            changeState(State.COMBAT, now);
        }
    }

    private void updateCombat(long now) {
        // 0. Đang trong chu kỳ khựng lại tung đòn: đứng yên, ngắm và bắn đúng nhịp
        if (isAttacking) {
            long elapsed = now - attackStartTime;
            if (target != null && !target.isDead()) {
                faceTarget(target);
                onAttackWindupTick(target, elapsed);
            }

            if (!hasFiredInCurrentAttack && elapsed >= attackWindupMs) {
                hasFiredInCurrentAttack = true;
                if (target != null && !target.isDead()) {
                    attack(target);
                }
            }

            if (elapsed >= attackPauseTotalMs) {
                isAttacking = false;
                onAttackFinished();
                recordAttack();
            }
            return;
        }

        if (!hasValidTarget()) {
            beginReturn(now);
            return;
        }

        // 1. Mất mục tiêu (ra ngoài tầm hoặc bị tường che khuất quá loseSightMs) -> SEARCH
        if (canPerceive(target, 1.15)) {
            lastSeenTime = now;
            lastSeenFeet = targetFeet();
        } else if (now - lastSeenTime >= loseSightMs) {
            vantageSpot = null;
            target = null;
            changeState(State.SEARCH, now);
            return;
        }

        // 2. Nếu đủ tầm và đường bắn thông thoáng -> bắt đầu lấy đà bắn
        if (canAttack() && isInAttackRange(target) && hasAttackLine()) {
            this.isAttacking = true;
            this.hasFiredInCurrentAttack = false;
            this.attackStartTime = now;
            faceTarget(target);
            onAttackWindupStart(target, now);
            return;
        }

        double distance = this.getCenter().distance(target.getCenter());
        double panicDist = getPanicDistance();

        // 3. Quá gần -> lùi tránh né có xét tường/góc phòng
        if (distance < panicDist) {
            vantageSpot = null;
            moveAway(target.getCenter());
            return;
        }

        // 4. Bị tường/cột chắn đường bắn -> tìm vị trí có tầm ngắm, không có thì đi vòng PathField
        if (!hasAttackLine()) {
            moveToAttackPosition(target, now);
            return;
        }

        vantageSpot = null;

        // 5. Quá xa -> tiến lại tới cự ly bắn
        if (distance > attackRange * 0.92) {
            chaseStep();
        } else {
            // 6. Trong cự ly lý tưởng -> strafe vuông góc và duy trì khoảng cách
            strafeAndMaintainDistance(target);
        }
    }

    private void updateSearch(long now) {
        if (hasValidTarget() && canPerceive(target)) {
            lastSeenTime = now;
            lastSeenFeet = targetFeet();
            changeState(State.COMBAT, now);
            return;
        }

        if (lastSeenFeet == null || now - stateStartTime >= searchMs) {
            beginReturn(now);
            return;
        }

        boolean arrived = moveToPoint(lastSeenFeet, moveSpeed * 0.85, 5, true);
        if (arrived) {
            // Tới vị trí thấy lần cuối: đảo mắt trái/phải ngắn rồi quay về nếu không thấy
            faceHorizontal(((now - stateStartTime) / 450) % 2 == 0);
            if (now - stateStartTime >= Math.min(searchMs, 1800)) {
                beginReturn(now);
            }
        }
    }

    private void beginReturn(long now) {
        target = null;
        vantageSpot = null;
        lastSeenFeet = null;
        changeState(State.RETURN, now);
    }

    private void updateReturn(long now) {
        if (hasValidTarget() && canPerceive(target)) {
            lastSeenTime = now;
            lastSeenFeet = targetFeet();
            changeState(State.COMBAT, now);
            return;
        }

        if (home == null || moveToPoint(home, moveSpeed * 0.75, 4, true)) {
            changeState(State.IDLE, now);
        }
    }

    private void changeState(State next, long now) {
        this.state = next;
        this.stateStartTime = now;
    }

    public State getState() {
        return state;
    }

    // ==================== Di chuyển & Tìm góc bắn thông minh ====================

    /** Tìm vị trí xung quanh có đường bắn thoáng tới target; nếu bị khuất hoàn toàn thì dùng PathField bám theo. */
    protected void moveToAttackPosition(ICombatEntity target, long now) {
        if (target == null) return;

        if (vantageSpot != null && now < vantageSpotUntil) {
            boolean arrived = moveToPoint(vantageSpot, moveSpeed, 3, true);
            if (arrived || hasAttackLine()) {
                vantageSpot = null;
            }
            return;
        }

        Point2D bestSpot = findVantagePoint(target);
        if (bestSpot != null) {
            vantageSpot = bestSpot;
            vantageSpotUntil = now + 350;
            moveToPoint(vantageSpot, moveSpeed, 3, true);
        } else {
            vantageSpot = null;
            chaseStep();
        }
    }

    private Point2D findVantagePoint(ICombatEntity target) {
        RoomData room = RoomData.current();
        Point2D myFeet = feetCenter();
        Point2D targetCenter = target.getCenter();
        double centerOffsetY = getCenter().getY() - myFeet.getY();
        double idealDist = (getPanicDistance() + attackRange * 0.85) * 0.5;

        Point2D best = null;
        double bestScore = Double.MAX_VALUE;
        double[] radii = {18.0, 34.0, 50.0};
        int angleCount = 12;

        for (double r : radii) {
            for (int i = 0; i < angleCount; i++) {
                double a = (2.0 * Math.PI * i) / angleCount;
                double fx = myFeet.getX() + Math.cos(a) * r;
                double fy = myFeet.getY() + Math.sin(a) * r;

                if (!canStandFeetAt(fx, fy, room)) {
                    continue;
                }
                if (room != null && !room.isSafePath(myFeet.getX(), myFeet.getY(), fx, fy, getFootWidth(), getFootHeight())) {
                    continue;
                }

                double cx = fx;
                double cy = fy + centerOffsetY;
                double distToTarget = Math.hypot(targetCenter.getX() - cx, targetCenter.getY() - cy);
                if (distToTarget > attackRange * 0.96 || distToTarget < getPanicDistance() * 0.75) {
                    continue;
                }
                if (!WallRayHelper.hasLineOfSight(cx, cy, targetCenter.getX(), targetCenter.getY())) {
                    continue;
                }

                double score = r * 0.65 + Math.abs(distToTarget - idealDist) * 0.5;
                if (score < bestScore) {
                    bestScore = score;
                    best = new Point2D.Double(fx, fy);
                }
            }
            if (best != null) {
                return best;
            }
        }
        return null;
    }

    private boolean canStandFeetAt(double fx, double fy, RoomData room) {
        double fw = getFootWidth();
        double fh = getFootHeight();
        Rectangle2D foot = new Rectangle2D.Double(fx - fw / 2.0, fy - fh / 2.0, fw, fh);
        if (room != null && room.isHazardOrBlocked(foot)) {
            return false;
        }
        double entityX = fx - getWidth() / 2.0;
        double entityY = fy - getHeight() + fh / 2.0;
        return canOccupySafely(entityX, entityY);
    }

    /**
     * Strafe vuông góc với hướng nhìn mục tiêu đồng thời duy trì khoảng cách lý tưởng.
     * Nếu hướng strafe bị tường, hố hoặc bẫy sàn chặn thì tự động đảo chiều ngay.
     */
    protected void strafeAndMaintainDistance(ICombatEntity target) {
        if (target == null || tickSeconds <= 0) return;

        long now = Game.time().sinceGameStart();
        if (now - lastStrafeSwitchTime >= strafeSwitchIntervalMs) {
            strafeDirection = -strafeDirection;
            lastStrafeSwitchTime = now;
        }

        Point2D me = getCenter();
        Point2D tc = target.getCenter();
        double rx = me.getX() - tc.getX();
        double ry = me.getY() - tc.getY();
        double dist = Math.hypot(rx, ry);
        if (dist < 1e-3) {
            strafeLeftRight(target);
            return;
        }
        double ux = rx / dist;
        double uy = ry / dist;

        // Giữ trong dải [safeDistance .. attackRange * 0.85]
        double idealMin = getPanicDistance() * 1.05;
        double idealMax = Math.max(idealMin + 10.0, attackRange * 0.82);
        double radialBias = 0.0;
        if (dist < idealMin) {
            radialBias = 0.35;
        } else if (dist > idealMax) {
            radialBias = -0.35;
        }

        double dirX = -uy * strafeDirection + ux * radialBias;
        double dirY = ux * strafeDirection + uy * radialBias;
        double len = Math.hypot(dirX, dirY);
        dirX /= len;
        dirY /= len;

        double probeDist = 10.0;
        if (!canStepSafelyInDirection(dirX, dirY, probeDist)) {
            double altDirX = uy * strafeDirection + ux * radialBias;
            double altDirY = -ux * strafeDirection + uy * radialBias;
            double altLen = Math.hypot(altDirX, altDirY);
            altDirX /= altLen;
            altDirY /= altLen;

            if (canStepSafelyInDirection(altDirX, altDirY, probeDist)) {
                if (now - lastWallFlipTime >= 180) {
                    strafeDirection = -strafeDirection;
                    lastStrafeSwitchTime = now;
                    lastWallFlipTime = now;
                }
                dirX = altDirX;
                dirY = altDirY;
            } else {
                // Cả hai bên đều bị tường/bẫy chắn -> đứng yên nhắm mục tiêu, tránh bước vào bẫy
                faceTarget(target);
                return;
            }
        }

        faceMovement(dirX);
        stepToward(new Point2D.Double(me.getX() + dirX * 16.0, me.getY() + dirY * 16.0), this.moveSpeed * 0.55);
    }

    /** Giữ phương thức cũ tương thích nếu lớp ngoài gọi trực tiếp. */
    protected void strafeLeftRight(ICombatEntity target) {
        strafeAndMaintainDistance(target);
    }

    /**
     * Chạy lùi thông minh (Wall & Trap-aware Kiting):
     * Nếu lùi thẳng bị tường/bẫy/góc phòng chặn sẽ tự rẽ lệch góc 35°..135° trượt thoát theo bờ an toàn.
     */
    protected void moveAway(Point2D from) {
        if (from == null) return;

        Point2D myCenter = this.getCenter();
        double dx = myCenter.getX() - from.getX();
        double dy = myCenter.getY() - from.getY();
        double length = Math.hypot(dx, dy);

        double baseAngle;
        if (length < 0.001) {
            baseAngle = isFacingLeft() ? 0.0 : Math.PI;
        } else {
            baseAngle = Math.atan2(dy, dx);
        }

        double[] offsetsDeg = {0, 35, -35, 70, -70, 105, -105, 135, -135};
        double bestDirX = 0;
        double bestDirY = 0;
        double bestScore = -Double.MAX_VALUE;
        RoomData room = RoomData.current();
        Point2D myFeet = feetCenter();

        for (double deg : offsetsDeg) {
            double ang = baseAngle + Math.toRadians(deg);
            double cx = Math.cos(ang);
            double cy = Math.sin(ang);
            if (!canStepSafelyInDirection(cx, cy, 8.0)) {
                continue;
            }
            double probeDist = 20.0;
            double px = myFeet.getX() + cx * probeDist;
            double py = myFeet.getY() + cy * probeDist;
            boolean fullClear = (room == null
                    ? canStandFeetAt(px, py, null)
                    : canStandFeetAt(px, py, room) && room.isSafePath(myFeet.getX(), myFeet.getY(), px, py, getFootWidth(), getFootHeight()));
            double clearFactor = fullClear ? 1.0 : 0.45;
            double awayAlignment = Math.cos(Math.toRadians(deg)); // 1.0 là lùi thẳng, -0.7 là lách góc
            double score = awayAlignment * 1.1 + clearFactor;
            if (score > bestScore) {
                bestScore = score;
                bestDirX = cx;
                bestDirY = cy;
            }
        }

        if (bestScore == -Double.MAX_VALUE) {
            // Bị kẹp giữa tường và bẫy/hố: đứng yên quay mặt nhắm mục tiêu
            faceTarget(target);
            return;
        }

        faceMovement(bestDirX);
        stepToward(new Point2D.Double(myCenter.getX() + bestDirX * Math.max(18.0, safeDistance),
                myCenter.getY() + bestDirY * Math.max(18.0, safeDistance)), this.moveSpeed * 0.9);
    }

    private boolean canStepSafelyInDirection(double dirX, double dirY, double dist) {
        Point2D myFeet = feetCenter();
        RoomData room = RoomData.current();
        double tx = myFeet.getX() + dirX * dist;
        double ty = myFeet.getY() + dirY * dist;
        if (!canStandFeetAt(tx, ty, room)) {
            return false;
        }
        return room == null || room.isSafePath(myFeet.getX(), myFeet.getY(), tx, ty, getFootWidth(), getFootHeight());
    }

    @Override
    public void moveTowards(Point2D destination) {
        if (destination != null) {
            faceMovement(destination.getX() - this.getCenter().getX());
        }
        super.moveTowards(destination);
    }

    @Override
    public abstract void attack(ICombatEntity target);

    // ==================== Getter / Setter ====================

    public double getSafeDistance() {
        return safeDistance;
    }

    public void setSafeDistance(double safeDistance) {
        this.safeDistance = safeDistance;
    }

    public double getProjectileSpeed() {
        return projectileSpeed;
    }

    public void setProjectileSpeed(double projectileSpeed) {
        this.projectileSpeed = projectileSpeed;
    }
}
