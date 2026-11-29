package entities.ranged;

import de.gurkenlabs.litiengine.entities.ICombatEntity;
import entities.MonsterType;

public class DocEnemy extends RangedEnemy {

    public DocEnemy() {
        super(MonsterType.DOC);
    }

    /** Doc giữ cự ly an toàn rộng hơn (1.5x safeDistance) để hit-and-run. */
    @Override
    protected double getPanicDistance() {
        return safeDistance * 1.5;
    }

    /**
     * Phóng dao găm (weapon_knife) bay thẳng về phía mục tiêu.
     */
    @Override
    public void attack(ICombatEntity target) {
        if (target == null || target.isDead()) return;

        new Projectile(
                "weapon_knife",
                this.getCenter(),
                target.getCenter(),
                this.getProjectileSpeed(),
                this.getDamage(),
                TEAM_PLAYER,
                null
        );
    }
}
