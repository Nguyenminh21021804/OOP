package entities.ranged;

import de.gurkenlabs.litiengine.Game;
import de.gurkenlabs.litiengine.entities.ICombatEntity;
import entities.Enemy;
import entities.MonsterType;

import java.awt.geom.Point2D;
import java.util.ArrayList;
import java.util.List;

/**
 * NecromancerEnemy — Phù thủy bóng tối bắn phép nhắm theo (homing) và triệu hồi lính xương.
 * 
 * Necromancer giữ khoảng cách xa, bắn đạn tối (dark_bolt) tự động
 * bám theo mục tiêu (homing), và định kỳ triệu hồi SkeletonEnemy
 * để gây áp lực lên người chơi.
 */
public class NecromancerEnemy extends RangedEnemy {

    // === Triệu hồi lính xương ===
    private long lastSummonTime = 0;                            // thời điểm triệu hồi lần cuối
    private long summonCooldownMs = 8000;                       // hồi chiêu triệu hồi: 8 giây
    private int maxSummons = 2;                                 // số lính xương tối đa cùng lúc
    private List<SkeletonEnemy> summonedMinions = new ArrayList<>();  // danh sách lính đã triệu hồi

    /**
     * Khởi tạo Necromancer với chỉ số cố định.
     * - Máu: 100, Sát thương: 18, Tốc độ: 1.5
     * - Tầm đánh: 280, Tầm phát hiện: 500, Hồi chiêu: 2.5 giây
     * - Khoảng cách an toàn: 180, Tốc độ đạn: 200
     */
    public NecromancerEnemy() {
        super(MonsterType.NECROMANCER);
    }

    /**
     * Tấn công — bắn đạn tối (dark_bolt) có khả năng bám theo mục tiêu (homing).
     * 
     * Đạn tối liên tục điều chỉnh hướng bay về phía mục tiêu mỗi frame,
     * khiến việc né tránh trở nên rất khó. Sử dụng Game.loop().attach()
     * để cập nhật vị trí đạn mỗi frame.
     */
    @Override
    public void attack(ICombatEntity target) {
        if (target == null || target.isDead()) {
            return;
        }

        // Bắn đạn tối homing có render và va chạm tường chuẩn qua Projectile
        new Projectile(
                "dark_bolt",
                this.getCenter(),
                target,
                this.getProjectileSpeed(),
                this.getDamage(),
                TEAM_PLAYER,
                null
        );
    }

    /**
     * Cập nhật AI mỗi frame.
     * 
     * Ngoài hành vi ranged bình thường (di chuyển, tấn công),
     * Necromancer còn:
     *   1. Dọn dẹp lính xương đã chết khỏi danh sách
     *   2. Kiểm tra điều kiện triệu hồi (hồi chiêu + số lượng)
     *   3. Triệu hồi lính xương mới nếu đủ điều kiện
     */
    @Override
    protected void updateAI() {
        // Gọi AI ranged bình thường — di chuyển, giữ khoảng cách, tấn công
        super.updateAI();

        // === Dọn dẹp lính xương đã chết ===
        cleanUpDeadMinions();

        // === Kiểm tra và triệu hồi lính xương mới (chỉ khi đang COMBAT và nhìn thấy mục tiêu) ===
        long now = Game.time().sinceGameStart();
        boolean cooldownElapsed = (now - lastSummonTime) >= summonCooldownMs;
        boolean canSummonMore = getAliveMinionsCount() < maxSummons;

        if (getState() == State.COMBAT && cooldownElapsed && canSummonMore && target != null && !target.isDead()) {
            summonMinion();
            lastSummonTime = now;
        }
    }

    /**
     * Triệu hồi một SkeletonEnemy tại vị trí hợp lệ (không kẹt tường) cạnh Necromancer.
     */
    private void summonMinion() {
        if (Game.world().environment() == null) return;

        SkeletonEnemy skeleton = new SkeletonEnemy();
        level.RoomData room = level.RoomData.current();
        Point2D myFeet = getFeetCenter();
        double spawnX = myFeet.getX();
        double spawnY = myFeet.getY();

        for (int attempt = 0; attempt < 6; attempt++) {
            double offsetX = (Math.random() - 0.5) * 36;
            double offsetY = (Math.random() - 0.5) * 36;
            double cx = myFeet.getX() + offsetX;
            double cy = myFeet.getY() + offsetY;
            if (room == null || !room.blocks(new java.awt.geom.Rectangle2D.Double(cx - 5, cy - 3, 10, 6))) {
                spawnX = cx;
                spawnY = cy;
                break;
            }
        }

        skeleton.placeFeetAt(spawnX, spawnY);
        int scaledHp = Math.max(12, Math.min(skeleton.getMaxHealth(), Math.max(12, this.getMaxHealth() / 2)));
        int scaledDmg = Math.max(1, Math.min(skeleton.getDamage(), this.getDamage()));
        skeleton.scaleForMap(scaledHp, scaledDmg);

        summonedMinions.add(skeleton);
        Game.world().environment().add(skeleton);
    }

    /**
     * Dọn dẹp lính xương đã chết khỏi danh sách.
     * Sử dụng Iterator để tránh ConcurrentModificationException.
     */
    private void cleanUpDeadMinions() {
        summonedMinions.removeIf(Enemy::isDead);
    }

    /**
     * Đếm số lính xương còn sống.
     */
    private int getAliveMinionsCount() {
        int count = 0;
        for (SkeletonEnemy minion : summonedMinions) {
            if (!minion.isDead()) {
                count++;
            }
        }
        return count;
    }

    // === Getter / Setter ===

    /** Lấy hồi chiêu triệu hồi (ms). */
    public long getSummonCooldownMs() {
        return summonCooldownMs;
    }

    /** Đặt hồi chiêu triệu hồi (ms). */
    public void setSummonCooldownMs(long summonCooldownMs) {
        this.summonCooldownMs = summonCooldownMs;
    }

    /** Lấy số lính xương tối đa. */
    public int getMaxSummons() {
        return maxSummons;
    }

    /** Đặt số lính xương tối đa. */
    public void setMaxSummons(int maxSummons) {
        this.maxSummons = maxSummons;
    }

    /** Lấy danh sách lính xương đã triệu hồi. */
    public List<SkeletonEnemy> getSummonedMinions() {
        return summonedMinions;
    }
}
