package entities.ranged;

import de.gurkenlabs.litiengine.Direction;
import de.gurkenlabs.litiengine.Game;
import de.gurkenlabs.litiengine.entities.ICombatEntity;
import de.gurkenlabs.litiengine.graphics.IRenderable;
import de.gurkenlabs.litiengine.graphics.ImageRenderer;
import de.gurkenlabs.litiengine.graphics.Spritesheet;
import de.gurkenlabs.litiengine.graphics.animation.Animation;
import de.gurkenlabs.litiengine.graphics.animation.AnimationController;
import de.gurkenlabs.litiengine.resources.Resources;
import entities.Enemy;
import entities.MonsterType;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

public class ShamanEnemy extends RangedEnemy implements IRenderable {

    private final Random random = new Random();

    // === Trạng thái niệm chú triệu hồi ===
    private boolean isCasting = false;
    private long castStartTime = 0;
    private final long castDuration = 800; // Niệm chú 800ms (vừa đủ thấy rõ động tác niệm)
    private Point2D targetSpawnPos = null;  // Vị trí vòng ma thuật triệu hồi

    // === Quản lý đệ tử triệu hồi ===
    private final int maxMinions = 3;
    private final List<Enemy> summonedMinions = new ArrayList<>();

    // === Quản lý hình ảnh gậy phép và vòng triệu hồi ===
    private Spritesheet staffSpritesheet;
    private Spritesheet summonSpritesheet;

    public ShamanEnemy() {
        super(MonsterType.ORC_SHAMAN);
        this.setName("");
        this.attackWindupMs = castDuration;
        this.attackPauseTotalMs = castDuration;
        registerRangedAnimations("orc-shaman");
    }

    @Override
    protected boolean usesDefaultRangedAnimations() {
        return false;
    }

    @Override
    protected boolean isBusyAttacking() {
        return super.isBusyAttacking() || isCasting;
    }

    @Override
    protected void updateAI() {
        cleanUpDeadMinions();
        super.updateAI();
    }

    @Override
    protected void onAttackWindupStart(ICombatEntity target, long now) {
        this.isCasting = true;
        this.castStartTime = now;
        this.targetSpawnPos = pickSafeSummonPos();
    }

    @Override
    public void attack(ICombatEntity target) {
        finishCasting();
    }

    @Override
    protected void onAttackFinished() {
        this.isCasting = false;
        this.targetSpawnPos = null;
    }

    @Override
    protected void onAttackInterrupted(boolean duringWindup) {
        this.isCasting = false;
        this.targetSpawnPos = null;
    }

    private Point2D pickSafeSummonPos() {
        Point2D myFeet = getFeetCenter();
        return Enemy.findSafeSummonFeet(myFeet.getX(), myFeet.getY(), 12.0, 8.0, 18.0, 42.0, 2.5);
    }

    /**
     * Hoàn tất niệm chú: Triệu hồi Skeleton hoặc Doc nếu chưa đủ đệ tử và tìm được ô an toàn,
     * nếu đã đủ đệ tử hoặc xung quanh bị bẫy/hố bao vây thì phóng cầu lửa ma pháp tấn công mục tiêu.
     */
    private void finishCasting() {
        if (Game.world().environment() == null) return;

        if (summonedMinions.size() < maxMinions) {
            Enemy minion = random.nextBoolean() ? new SkeletonEnemy() : new DocEnemy();
            level.RoomData room = level.RoomData.current();
            Point2D spawnFeet = targetSpawnPos;
            double fw = minion.getFootWidth();
            double fh = minion.getFootHeight();
            if (spawnFeet != null && room != null && room.isHazardOrBlocked(
                    new java.awt.geom.Rectangle2D.Double(spawnFeet.getX() - fw / 2.0 - 2.0,
                            spawnFeet.getY() - fh / 2.0 - 2.0, fw + 4.0, fh + 4.0))) {
                spawnFeet = null;
            }
            if (spawnFeet == null) {
                Point2D myFeet = getFeetCenter();
                spawnFeet = Enemy.findSafeSummonFeet(myFeet.getX(), myFeet.getY(), fw, fh, 18.0, 42.0, 2.5);
            }
            if (spawnFeet != null) {
                minion.placeFeetAt(spawnFeet.getX(), spawnFeet.getY());
                minion.setTeam(TEAM_ENEMY);
                int scaledHp = Math.max(12, Math.min(minion.getMaxHealth(), Math.max(12, this.getMaxHealth() / 2)));
                int scaledDmg = Math.max(1, Math.min(minion.getDamage(), this.getDamage()));
                minion.scaleForMap(scaledHp, scaledDmg);

                summonedMinions.add(minion);
                Game.world().environment().add(minion);
                return;
            }
        }

        // Đã đủ đệ tử hoặc không có vị trí an toàn -> phóng đạn lửa ma pháp từ gậy phép vào mục tiêu
        if (target != null && !target.isDead()) {
            new Projectile(
                    "fire-bullet",
                    this.getCenter(),
                    target.getCenter(),
                    this.getProjectileSpeed(),
                    this.getDamage(),
                    TEAM_PLAYER,
                    null
            );
        }
    }

    /**
     * Dọn dẹp những đệ tử đã chết khỏi danh sách quản lý.
     */
    private void cleanUpDeadMinions() {
        summonedMinions.removeIf(Enemy::isDead);
    }

    @Override
    public void loaded(de.gurkenlabs.litiengine.environment.Environment env) {
        super.loaded(env);
        if (env != null) {
            env.add(this, de.gurkenlabs.litiengine.graphics.RenderType.OVERLAY);
        }
    }

    /**
     * Vẽ chi tiết Shaman cầm gậy phép đỏ và vòng ma thuật triệu hồi:
     * - Gậy phép được thu nhỏ tỉ lệ 0.65x (~19.5px chiều cao, vừa vặn chuẩn mực với thân Shaman 23px).
     * - Vị trí gậy neo chặt chẽ, không bị giật trái phải khi lượn qua lại.
     * - Khi niệm chú (isCasting): Gậy giơ cao lên, vòng ma thuật (summon) quay sáng dưới đất.
     */
    @Override
    public void render(Graphics2D g) {
        if (isDead()) return;

        if (staffSpritesheet == null) {
            staffSpritesheet = Resources.spritesheets().get("weapon_red_magic_staff");
        }
        if (summonSpritesheet == null) {
            summonSpritesheet = Resources.spritesheets().get("summon");
            if (summonSpritesheet == null) {
                summonSpritesheet = Resources.spritesheets().get("summon-idle");
            }
        }

        Point2D centerLoc = (Game.world().camera() != null)
                ? Game.world().camera().getViewportLocation(this.getCenter())
                : this.getCenter();

        // 1. Vẽ cây gậy phép đỏ (weapon_red_magic_staff) với tỉ lệ vừa vặn (thu nhỏ 0.65x, chống giật)
        if (staffSpritesheet != null) {
            BufferedImage staffImg = staffSpritesheet.getSprite(0);
            if (staffImg != null) {
                Object oldInterpolation = g.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);

                double staffScale = 0.45; // Thu nhỏ còn 45% (~13.5px chiều cao, thon gọn vừa tay cầm của Shaman)

                // Vị trí gậy: khi niệm chú giơ cao lên (-8px), bình thường cầm bên hông (+1px)
                double staffOffsetY = isCasting ? -8.0 : 1.0;
                double staffOffsetX = isFacingLeft() ? -8.0 : 4.0;

                double sx = centerLoc.getX() + staffOffsetX;
                double sy = centerLoc.getY() + staffOffsetY;

                // Độ nghiêng của gậy: giơ gậy nghiêng về phía trước khi niệm chú
                double staffAngle = isCasting ? (isFacingLeft() ? -16.0 : 16.0) : (isFacingLeft() ? -5.0 : 5.0);

                AffineTransform tx = new AffineTransform();
                tx.translate(sx, sy);
                tx.scale(staffScale, staffScale);
                tx.rotate(Math.toRadians(staffAngle), staffImg.getWidth() / 2.0, staffImg.getHeight() / 2.0);

                g.drawImage(staffImg, tx, null);

                if (oldInterpolation != null) {
                    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, oldInterpolation);
                }
            }
        }

        // 2. Vẽ vòng ma thuật triệu hồi dưới đất khi đang niệm chú (800ms)
        if (isCasting && targetSpawnPos != null && summonSpritesheet != null) {
            Point2D summonViewLoc = Game.world().camera().getViewportLocation(targetSpawnPos);

            // Chạy 4 frame hoạt họa của vòng ma thuật xoay tròn
            int totalFrames = summonSpritesheet.getTotalNumberOfSprites();
            int frame = totalFrames > 1 ? (int) ((Game.time().sinceGameStart() / 90) % totalFrames) : 0;
            BufferedImage summonImg = summonSpritesheet.getSprite(frame);

            if (summonImg != null) {
                double cx = summonViewLoc.getX() - summonImg.getWidth() / 2.0;
                double cy = summonViewLoc.getY() - summonImg.getHeight() / 2.0;
                ImageRenderer.render(g, summonImg, cx, cy);
            }
        }
    }

    // === Getter / Setter ===

    public boolean isCasting() {
        return isCasting;
    }

    public List<Enemy> getSummonedMinions() {
        return summonedMinions;
    }
}
