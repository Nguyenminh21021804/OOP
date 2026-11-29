package traps;

import de.gurkenlabs.litiengine.Game;
import de.gurkenlabs.litiengine.entities.Entity;
import de.gurkenlabs.litiengine.graphics.IRenderable;
import de.gurkenlabs.litiengine.graphics.RenderType;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;

/**
 * Rương phần thưởng trong phòng: ẩn khi còn quái, tự hiện ra khi dọn sạch phòng
 * và mở bảng chọn tăng 1 chỉ số cho Player khi chạm vào.
 */
public class ChestEntity extends Entity implements IRenderable {

    private static BufferedImage[] closedFrames;
    private static BufferedImage[] openFrames;
    private static boolean assetsLoaded = false;

    private final String chestId;
    private final double worldW;
    private final double worldH;
    private final BufferedImage[] fallbackFrames;

    private boolean revealed = false;
    private boolean claimed = false;
    private long openedAtMs = 0L;

    public ChestEntity(
            String chestId,
            double topLeftX,
            double topLeftY,
            double width,
            double height,
            BufferedImage[] fallbackFrames
    ) {
        super();
        ensureAssetsLoaded();
        this.chestId = chestId;
        this.worldW = Math.max(12.0, width);
        this.worldH = Math.max(12.0, height);
        this.fallbackFrames = (fallbackFrames != null) ? fallbackFrames : new BufferedImage[0];

        this.setRenderType(RenderType.NORMAL);
        this.setLocation(topLeftX, topLeftY);
        this.setWidth(this.worldW);
        this.setHeight(this.worldH);
    }

    private static synchronized void ensureAssetsLoaded() {
        if (assetsLoaded) return;
        assetsLoaded = true;
        closedFrames = loadSequence("2D Pixel Dungeon Asset Pack/items and trap_animation/chest/chest_");
        openFrames = loadSequence("2D Pixel Dungeon Asset Pack/items and trap_animation/chest/chest_open_");
    }

    private static BufferedImage[] loadSequence(String prefix) {
        BufferedImage[] arr = new BufferedImage[4];
        int count = 0;
        for (int i = 0; i < 4; i++) {
            BufferedImage img = MapHazardLoader.loadImage(prefix + (i + 1) + ".png");
            if (img != null) {
                arr[i] = img;
                count++;
            }
        }
        if (count == 0) {
            return new BufferedImage[0];
        }
        if (count < 4) {
            BufferedImage[] trimmed = new BufferedImage[count];
            int idx = 0;
            for (BufferedImage b : arr) {
                if (b != null) trimmed[idx++] = b;
            }
            return trimmed;
        }
        return arr;
    }

    public String getChestId() {
        return chestId;
    }

    public boolean isRevealed() {
        return revealed;
    }

    public boolean isClaimed() {
        return claimed;
    }

    public boolean isInteractable() {
        return revealed && !claimed;
    }

    public void reveal(boolean alreadyClaimed) {
        this.revealed = true;
        if (alreadyClaimed) {
            this.claimed = true;
            this.openedAtMs = 0L;
        }
    }

    public void markOpened() {
        if (!this.claimed) {
            this.claimed = true;
            this.openedAtMs = System.currentTimeMillis();
        }
    }

    public Rectangle2D getTouchBox() {
        double pad = 3.0;
        return new Rectangle2D.Double(
                getX() - pad,
                getY() - pad,
                worldW + pad * 2.0,
                worldH + pad * 2.0
        );
    }

    private BufferedImage selectCurrentFrame(long nowMs) {
        if (claimed) {
            if (openFrames.length > 0) {
                if (openedAtMs <= 0L) {
                    return openFrames[openFrames.length - 1];
                }
                int idx = (int) Math.min(openFrames.length - 1, Math.max(0L, (nowMs - openedAtMs) / 90L));
                return openFrames[idx];
            }
        } else if (closedFrames.length > 0) {
            int idx = (int) ((nowMs / 180L) % closedFrames.length);
            return closedFrames[idx];
        }
        return (fallbackFrames.length > 0) ? fallbackFrames[0] : null;
    }

    @Override
    public void render(Graphics2D g) {
        if (!revealed || Game.world().camera() == null) return;

        long now = System.currentTimeMillis();
        BufferedImage frame = selectCurrentFrame(now);
        Point2D vp = Game.world().camera().getViewportLocation(new Point2D.Double(getX(), getY()));
        if (vp == null) return;

        int dx = (int) Math.round(vp.getX());
        int dy = (int) Math.round(vp.getY());
        int dw = (int) Math.round(worldW);
        int dh = (int) Math.round(worldH);

        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);

        if (!claimed) {
            double pulse = 0.5 + 0.5 * Math.sin(now / 210.0);
            g2.setColor(new Color(255, 215, 75, (int) Math.round(55 + 50 * pulse)));
            g2.fillOval(dx - 2, dy + dh - 5, dw + 4, 6);
        }

        if (frame != null) {
            g2.drawImage(frame, dx, dy, dw, dh, null);
        } else {
            g2.setColor(claimed ? new Color(115, 82, 46) : new Color(210, 160, 55));
            g2.fillRect(dx + 2, dy + 3, Math.max(8, dw - 4), Math.max(8, dh - 5));
            g2.setColor(new Color(65, 40, 20));
            g2.drawRect(dx + 2, dy + 3, Math.max(8, dw - 4), Math.max(8, dh - 5));
        }
        g2.dispose();
    }
}
