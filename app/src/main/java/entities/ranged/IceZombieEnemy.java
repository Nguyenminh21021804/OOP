package entities.ranged;

import de.gurkenlabs.litiengine.Game;
import de.gurkenlabs.litiengine.entities.ICombatEntity;
import de.gurkenlabs.litiengine.entities.IMobileEntity;
import entities.MonsterType;
import player.Player;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * IceZombieEnemy — Zombie băng bắn đạn băng (ice bullet) làm chậm đối thủ.
 * 
 * Ice Zombie di chuyển chậm rãi nhưng phóng đạn băng từ xa.
 * Khi đạn trúng người chơi, nó sẽ gây sát thương và giảm 50% tốc độ di chuyển
 * của người chơi trong 2 giây.
 */
public class IceZombieEnemy extends RangedEnemy {

    // === Hiệu ứng làm chậm ===
    private double slowDuration = 2000;  // thời gian làm chậm (ms)
    private double slowFactor = 0.5;     // hệ số giảm tốc (còn 50% tốc độ)

    private static final class SlowState {
        final float baseVelocity;
        long slowUntil;
        int token;

        SlowState(float baseVelocity, long slowUntil, int token) {
            this.baseVelocity = baseVelocity;
            this.slowUntil = slowUntil;
            this.token = token;
        }
    }

    private static final Map<IMobileEntity, SlowState> SLOW_STATES = new WeakHashMap<>();

    /**
     * Khởi tạo Ice Zombie.
     * Sprite: "ice_zombie" (tự động nhận ice_zombie-idle và ice_zombie-walk)
     * Đạn: "ice bullet"
     */
    public IceZombieEnemy() {
        super(MonsterType.ICE_ZOMBIE);
    }

    /**
     * Bắn đạn băng (ice bullet) bay về phía mục tiêu.
     * Khi đạn chạm người chơi, gây sát thương và kích hoạt hiệu ứng làm chậm.
     */
    @Override
    public void attack(ICombatEntity target) {
        if (target == null || target.isDead()) {
            return;
        }

        // Bắn đạn băng thực sự vào thế giới game
        new Projectile(
                "ice-bullet",               // sprite đạn băng từ sprites/monsters/ice-bullet.png
                this.getCenter(),           // điểm bắn
                target.getCenter(),         // đích nhắm
                this.getProjectileSpeed(),  // tốc độ bay
                this.getDamage(),           // sát thương
                TEAM_PLAYER,                          // mục tiêu đội 1 (Player)
                this::applySlowEffect       // hiệu ứng làm chậm khi trúng
        );
    }

    /**
     * Áp dụng hiệu ứng làm chậm lên mục tiêu khi đạn băng bắn trúng.
     * Nếu trúng nhiều lần liên tiếp: gia hạn thời gian chậm và khôi phục đúng tốc độ gốc ban đầu.
     */
    private void applySlowEffect(ICombatEntity target) {
        if (target == null || target.isDead()) {
            return;
        }

        if (target instanceof Player p) {
            p.applySlow(slowFactor, (long) slowDuration);
            return;
        }

        if (!(target instanceof IMobileEntity mobileTarget)) {
            return;
        }

        long now = Game.time().sinceGameStart();
        long expiresAt = now + (long) slowDuration;
        final SlowState state;
        final int expectedToken;
        synchronized (SLOW_STATES) {
            SlowState existing = SLOW_STATES.get(mobileTarget);
            if (existing != null && now < existing.slowUntil) {
                existing.slowUntil = Math.max(existing.slowUntil, expiresAt);
                existing.token++;
                state = existing;
            } else {
                float trueBase = mobileTarget.getVelocity().getModifiedValue();
                state = new SlowState(trueBase, expiresAt, 1);
                SLOW_STATES.put(mobileTarget, state);
            }
            expectedToken = state.token;
        }

        float slowedSpeed = (float) (state.baseVelocity * slowFactor);
        mobileTarget.setVelocity(slowedSpeed);

        // Chỉ khôi phục tốc độ gốc nếu đây là lần slow cuối cùng còn hiệu lực
        Game.loop().perform((int) slowDuration, () -> {
            synchronized (SLOW_STATES) {
                SlowState current = SLOW_STATES.get(mobileTarget);
                if (current == state && current.token == expectedToken) {
                    SLOW_STATES.remove(mobileTarget);
                    if (!target.isDead()) {
                        mobileTarget.setVelocity(current.baseVelocity);
                    }
                }
            }
        });
    }

    // === Getter / Setter ===

    public double getSlowDuration() {
        return slowDuration;
    }

    public void setSlowDuration(double slowDuration) {
        this.slowDuration = slowDuration;
    }

    public double getSlowFactor() {
        return slowFactor;
    }

    public void setSlowFactor(double slowFactor) {
        this.slowFactor = slowFactor;
    }
}
