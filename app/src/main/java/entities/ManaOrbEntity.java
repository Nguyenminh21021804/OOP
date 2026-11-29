package entities;

import de.gurkenlabs.litiengine.Game;
import de.gurkenlabs.litiengine.IUpdateable;
import de.gurkenlabs.litiengine.entities.Creature;
import de.gurkenlabs.litiengine.entities.ICombatEntity;
import de.gurkenlabs.litiengine.environment.Environment;
import de.gurkenlabs.litiengine.graphics.IRenderable;
import de.gurkenlabs.litiengine.graphics.RenderType;
import player.Player;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.Point2D;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Cục Mana rơi ra khi hạ gục quái:
 *  - Nảy nhẹ ra khỏi vị trí quái chết trong ~240ms đầu để người chơi nhìn rõ.
 *  - Sau đó tự động tăng tốc bay về phía Player và hồi Mana khi chạm vào.
 */
public class ManaOrbEntity extends Creature implements IUpdateable, IRenderable {

    private static final long POP_DURATION_MS = 240;
    private static final long MAX_LIFETIME_MS = 12000;
    private static final double PICKUP_RADIUS = 10.0;
    private static final double MIN_FLY_SPEED = 95.0;
    private static final double MAX_FLY_SPEED = 245.0;

    private final int manaAmount;
    private final long bornTimeMs;
    private final Environment spawnEnvironment;

    private double vx;
    private double vy;
    private double flySpeed = MIN_FLY_SPEED;
    private boolean active = true;
    private Player cachedPlayer;

    public ManaOrbEntity(double worldCenterX, double worldCenterY, int manaAmount) {
        super();
        this.manaAmount = Math.max(1, manaAmount);
        this.bornTimeMs = System.currentTimeMillis();
        this.spawnEnvironment = Game.world().environment();

        ThreadLocalRandom rng = ThreadLocalRandom.current();
        this.vx = (rng.nextDouble() - 0.5) * 52.0;
        this.vy = -26.0 - rng.nextDouble() * 22.0;

        this.setSize(8, 8);
        this.setLocation(worldCenterX - 4.0, worldCenterY - 4.0);
        this.setScaling(false);
        this.setCollision(false);
        this.setIndestructible(true);
        if (this.animations() != null) {
            this.animations().setEnabled(false);
        }

        if (this.spawnEnvironment != null) {
            this.spawnEnvironment.add(this);
            this.spawnEnvironment.add((IRenderable) this, RenderType.OVERLAY);
        }
        Game.loop().attach(this);
    }

    /** Tính xác suất rơi và sinh cục Mana từ quái/Boss vừa chết. */
    public static void tryDropFrom(Enemy enemy) {
        if (enemy == null || Game.world().environment() == null) {
            return;
        }
        boolean isBoss = (enemy instanceof DemonBossEnemy) || (enemy instanceof ZombieBossEnemy);
        boolean isElite = enemy.getSpriteName() != null && enemy.getSpriteName().endsWith("_elite");

        double dropChance = isBoss ? 1.0 : (isElite ? 0.85 : 0.60);
        if (ThreadLocalRandom.current().nextDouble() >= dropChance) {
            return;
        }

        int amount = isBoss ? 50 : (isElite ? 25 : 15);
        Point2D c = enemy.getCenter();
        new ManaOrbEntity(c.getX(), c.getY(), amount);
    }

    @Override
    public void update() {
        if (!active) {
            return;
        }
        Environment env = Game.world().environment();
        if (env == null || env != spawnEnvironment) {
            destroy();
            return;
        }

        long elapsed = System.currentTimeMillis() - bornTimeMs;
        if (elapsed >= MAX_LIFETIME_MS) {
            destroy();
            return;
        }

        double dt = Math.min(0.05, Math.max(0.001, Game.loop().getDeltaTime() / 1000.0));

        // Pha 1: nảy nhẹ tại chỗ rơi ra
        if (elapsed < POP_DURATION_MS) {
            vy += 170.0 * dt;
            setLocation(getX() + vx * dt, getY() + vy * dt);
            return;
        }

        // Pha 2: tự động bay về phía Player
        Player target = findPlayer(env);
        if (target == null || target.isDead()) {
            return;
        }

        Point2D me = getCenter();
        Point2D pc = target.getCenter();
        double dx = pc.getX() - me.getX();
        double dy = pc.getY() - me.getY();
        double dist = Math.hypot(dx, dy);

        if (dist <= PICKUP_RADIUS) {
            collectBy(target);
            return;
        }

        flySpeed = Math.min(MAX_FLY_SPEED, flySpeed + 340.0 * dt);
        double step = Math.min(dist, flySpeed * dt);
        setLocation(getX() + (dx / dist) * step, getY() + (dy / dist) * step);
    }

    private void collectBy(Player player) {
        int before = player.getMana();
        player.restoreMana(manaAmount);
        int gained = player.getMana() - before;
        if (gained > 0) {
            player.showNotice("+" + gained + " Mana");
        }
        destroy();
    }

    private Player findPlayer(Environment env) {
        if (cachedPlayer != null && !cachedPlayer.isDead()) {
            return cachedPlayer;
        }
        for (ICombatEntity e : env.getCombatEntities()) {
            if (e instanceof Player p) {
                cachedPlayer = p;
                return p;
            }
        }
        return null;
    }

    @Override
    public void render(Graphics2D g) {
        if (!active) {
            return;
        }
        Point2D wc = getCenter();
        Point2D vp = (Game.world().camera() != null)
                ? Game.world().camera().getViewportLocation(wc)
                : wc;

        long elapsed = System.currentTimeMillis() - bornTimeMs;
        double pulse = 0.5 + 0.5 * Math.sin(elapsed * 0.012);
        int cx = (int) Math.round(vp.getX());
        int cy = (int) Math.round(vp.getY());

        Graphics2D g2 = (Graphics2D) g.create();
        try {
            // Hào quang xanh dương dịu
            int glowAlpha = (int) (75 + 55 * pulse);
            g2.setColor(new Color(70, 175, 255, glowAlpha));
            g2.fillOval(cx - 6, cy - 6, 12, 12);

            // Viền tối pixel
            g2.setColor(new Color(20, 48, 118));
            g2.fillRect(cx - 3, cy - 2, 6, 4);
            g2.fillRect(cx - 2, cy - 3, 4, 6);

            // Thân cầu mana xanh dương
            g2.setColor(new Color(45, 135, 245));
            g2.fillRect(cx - 2, cy - 2, 4, 4);

            // Lõi sáng cyan + điểm lóe trắng
            g2.setColor(new Color(170, 232, 255));
            g2.fillRect(cx - 1, cy - 1, 2, 2);
            g2.setColor(Color.WHITE);
            g2.fillRect(cx - 1, cy - 1, 1, 1);
        } finally {
            g2.dispose();
        }
    }

    public int getManaAmount() {
        return manaAmount;
    }

    public boolean isActive() {
        return active;
    }

    public void destroy() {
        if (!active) {
            return;
        }
        active = false;
        Game.loop().detach(this);
        if (Game.world().environment() != null) {
            Game.world().environment().remove(this);
            Game.world().environment().removeRenderable(this);
        }
    }
}
