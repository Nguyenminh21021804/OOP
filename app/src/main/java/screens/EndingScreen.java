package screens;

import de.gurkenlabs.litiengine.Game;
import de.gurkenlabs.litiengine.gui.GuiComponent;
import de.gurkenlabs.litiengine.gui.screens.GameScreen;
import de.gurkenlabs.litiengine.input.Input;
import de.gurkenlabs.litiengine.resources.Resources;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.KeyEvent;

/**
 * Màn hình Kết thúc (Ending) sau khi người chơi đánh bại Boss cuối ở Stage 2 và bước qua Cổng Kết Thúc.
 */
public class EndingScreen extends GameScreen {
    public static final String NAME = "ENDING";

    public static class RunSummary {
        public final String heroName;
        public final String heroRole;
        public final String weapon1;
        public final String weapon2;
        public final int maxHp;
        public final int maxArmor;
        public final int maxMana;
        public final int bonusDamage;
        public final int mapsCleared;
        public final long durationMs;

        public RunSummary(
                String heroName,
                String heroRole,
                String weapon1,
                String weapon2,
                int maxHp,
                int maxArmor,
                int maxMana,
                int bonusDamage,
                int mapsCleared,
                long durationMs
        ) {
            this.heroName = heroName;
            this.heroRole = heroRole;
            this.weapon1 = weapon1;
            this.weapon2 = weapon2;
            this.maxHp = maxHp;
            this.maxArmor = maxArmor;
            this.maxMana = maxMana;
            this.bonusDamage = bonusDamage;
            this.mapsCleared = mapsCleared;
            this.durationMs = Math.max(0L, durationMs);
        }
    }

    private static final int PANEL_W = 860;
    private static final int PANEL_H = 342;
    private static final int BTN_W = 220;
    private static final int BTN_H = 50;

    private static final Color PANEL_BG = new Color(18, 14, 24, 224);
    private static final Color BORDER_GOLD = new Color(235, 192, 96);
    private static final Color BORDER_INNER = new Color(125, 102, 76);
    private static final Color DIVIDER_COLOR = new Color(115, 95, 72, 175);
    private static final Color SHADOW = new Color(18, 8, 6);
    private static final Color TITLE_GOLD = new Color(255, 220, 105);
    private static final Color SUB_CYAN = new Color(170, 228, 250);
    private static final Color STORY_TEXT = new Color(242, 232, 206);
    private static final Color STAT_ACCENT = new Color(255, 205, 115);

    private static RunSummary latestSummary = defaultSummary();

    private PixelButton playAgainBtn;
    private PixelButton creditsBtn;
    private PixelButton menuBtn;

    private Font uiBaseFont;
    private Font titleFont;
    private Font subtitleFont;
    private Font sectionFont;
    private Font bodyFont;
    private Font statFont;
    private double fontScale = -1;
    private double lastW = -1;
    private double lastH = -1;

    public EndingScreen() {
        super(NAME);
    }

    public static void setRunSummary(RunSummary summary) {
        latestSummary = (summary != null) ? summary : defaultSummary();
    }

    public static RunSummary getLatestSummary() {
        return latestSummary;
    }

    private static RunSummary defaultSummary() {
        return new RunSummary(
                "Jade Knight",
                "Balanced",
                "Kiem Lv3",
                "Cung Lv3",
                7,
                6,
                230,
                2,
                10,
                0L
        );
    }

    @Override
    protected void initializeComponents() {
        playAgainBtn = new PixelButton(0, 0, BTN_W, BTN_H, "Play Again");
        creditsBtn = new PixelButton(0, 0, BTN_W, BTN_H, "Credits");
        menuBtn = new PixelButton(0, 0, BTN_W, BTN_H, "Main Menu");

        playAgainBtn.onClicked(e -> Game.screens().display(CharacterSelectScreen.NAME));
        creditsBtn.onClicked(e -> Game.screens().display(CreditsScreen.NAME));
        menuBtn.onClicked(e -> Game.screens().display(MainMenuScreen.NAME));

        getComponents().add(playAgainBtn);
        getComponents().add(creditsBtn);
        getComponents().add(menuBtn);

        Input.keyboard().onKeyPressed(e -> {
            if (Game.screens().current() != this) return;
            int code = e.getKeyCode();
            if (code == KeyEvent.VK_ESCAPE) {
                Game.screens().display(MainMenuScreen.NAME);
            } else if (code == KeyEvent.VK_ENTER) {
                Game.screens().display(CharacterSelectScreen.NAME);
            }
        });
    }

    @Override
    public void prepare() {
        super.prepare();
        if (Game.world().environment() != null) {
            Game.world().unloadEnvironment();
        }
        lastW = -1;
        lastH = -1;
    }

    private void layout(Viewport v) {
        double k = v.k;
        double gap = 28.0 * k;
        double totalW = BTN_W * 3.0 * k + gap * 2.0;
        double startX = (v.w - totalW) / 2.0;
        double btnY = v.offsetY + (Viewport.UI_H - 96.0) * k;

        playAgainBtn.setScale(k);
        creditsBtn.setScale(k);
        menuBtn.setScale(k);

        playAgainBtn.setLocation(startX, btnY);
        creditsBtn.setLocation(startX + BTN_W * k + gap, btnY);
        menuBtn.setLocation(startX + (BTN_W * k + gap) * 2.0, btnY);
    }

    private void ensureFonts(double k) {
        if (titleFont != null && Math.abs(fontScale - k) < 0.001) {
            return;
        }
        fontScale = k;
        if (uiBaseFont == null) {
            try {
                uiBaseFont = Resources.fonts().get("font/PeaberryBase.ttf");
            } catch (Exception ignored) {
                uiBaseFont = null;
            }
        }
        titleFont = derive(Font.BOLD, Math.max(26, 40 * k));
        subtitleFont = derive(Font.BOLD, Math.max(13, 17 * k));
        sectionFont = derive(Font.BOLD, Math.max(14, 17 * k));
        bodyFont = derive(Font.PLAIN, Math.max(12, 15 * k));
        statFont = derive(Font.BOLD, Math.max(11, 13.5 * k));
    }

    private Font derive(int style, double size) {
        float px = (float) Math.max(10.0, size);
        if (uiBaseFont != null) {
            return uiBaseFont.deriveFont(style, px);
        }
        return new Font("Dialog", style, Math.round(px));
    }

    @Override
    public void render(Graphics2D g) {
        Viewport v = Viewport.current();
        if (v.w != lastW || v.h != lastH) {
            lastW = v.w;
            lastH = v.h;
            layout(v);
        }
        ensureFonts(v.k);

        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
        double k = v.k;

        // 1. Nền hầm ngục + ánh sáng bình minh vàng ấm
        MenuBackground.get().draw(g, v);
        GradientPaint dawn = new GradientPaint(
                0, 0, new Color(18, 12, 28, 135),
                0, (float) v.h, new Color(75, 48, 22, 145)
        );
        g.setPaint(dawn);
        g.fillRect(0, 0, (int) Math.ceil(v.w), (int) Math.ceil(v.h));

        drawFloatingEmbers(g, v);

        // 2. Tiêu đề Chiến thắng (dùng Title Case để giữ đầy đủ dấu tiếng Việt trong PeaberryBase.ttf)
        String title = "Chiến Thắng!";
        g.setFont(titleFont);
        FontMetrics tfm = g.getFontMetrics();
        int tx = (int) Math.round((v.w - tfm.stringWidth(title)) / 2.0);
        int ty = (int) Math.round(v.offsetY + 76 * k);
        drawTextShadow(g, title, tx, ty, TITLE_GOLD, Math.max(2, (int) Math.round(3 * k)));

        String subTitle = "The Last Knight  —  Ánh sáng trở lại với Hầm Ngục";
        g.setFont(subtitleFont);
        FontMetrics sfm = g.getFontMetrics();
        int sx = (int) Math.round((v.w - sfm.stringWidth(subTitle)) / 2.0);
        int sy = ty + (int) Math.round(30 * k);
        drawTextShadow(g, subTitle, sx, sy, SUB_CYAN, Math.max(1, (int) Math.round(2 * k)));

        // 3. Khung cốt truyện Ending & thống kê chuyến đi
        int px = (int) Math.round((v.w - PANEL_W * k) / 2.0);
        int py = (int) Math.round(v.offsetY + 128 * k);
        int pw = (int) Math.round(PANEL_W * k);
        int ph = (int) Math.round(PANEL_H * k);

        g.setColor(PANEL_BG);
        g.fillRoundRect(px, py, pw, ph, (int) Math.round(14 * k), (int) Math.round(14 * k));
        g.setColor(BORDER_GOLD);
        g.setStroke(new BasicStroke((float) Math.max(2.0, 2.6 * k)));
        g.drawRoundRect(px, py, pw, ph, (int) Math.round(14 * k), (int) Math.round(14 * k));
        g.setColor(BORDER_INNER);
        g.setStroke(new BasicStroke((float) Math.max(1.0, 1.4 * k)));
        int inset = (int) Math.round(5 * k);
        g.drawRoundRect(px + inset, py + inset, pw - inset * 2, ph - inset * 2,
                (int) Math.round(10 * k), (int) Math.round(10 * k));

        RunSummary s = (latestSummary != null) ? latestSummary : defaultSummary();
        String weaponCombined = (s.weapon2 != null && !s.weapon2.isEmpty())
                ? (s.weapon1 + " & " + s.weapon2)
                : s.weapon1;

        int cy = py + (int) Math.round(42 * k);
        g.setFont(sectionFont);
        FontMetrics secFm = g.getFontMetrics();
        String epilogueHeader = "— Lời Kết Hành Trình —";
        drawCentered(g, epilogueHeader, px, pw, cy, STAT_ACCENT, secFm);

        String[] storyLines = {
            "Ngọn lửa hắc ám của Chúa Quỷ Tầng 1 và Ác Linh Hầm Mộ Tầng 2 đã bị dập tắt.",
            "Cánh cổng ánh sáng cuối cùng mở ra, giải thoát vương quốc khỏi lời nguyền bóng tối.",
            "Tên tuổi của " + s.heroName + " cùng " + weaponCombined + " sẽ mãi được lưu truyền!"
        };
        g.setFont(bodyFont);
        FontMetrics bfm = g.getFontMetrics();
        cy += (int) Math.round(34 * k);
        for (String line : storyLines) {
            drawCentered(g, line, px, pw, cy, STORY_TEXT, bfm);
            cy += (int) Math.round(30 * k);
        }

        // Đường phân cách
        int divY = py + (int) Math.round(186 * k);
        g.setColor(DIVIDER_COLOR);
        g.drawLine(px + (int) Math.round(42 * k), divY, px + pw - (int) Math.round(42 * k), divY);

        // Thống kê tổng kết
        g.setFont(sectionFont);
        drawCentered(g, "— Thành Tích Chinh Phục —", px, pw, divY + (int) Math.round(30 * k), STAT_ACCENT, g.getFontMetrics());

        g.setFont(statFont);
        FontMetrics stFm = g.getFontMetrics();
        String timeStr = formatDuration(s.durationMs);
        String line1 = "Chiến binh: " + s.heroName + " (" + s.heroRole + ")   |   Số phòng đã vượt: " + s.mapsCleared;
        String line2 = "Vũ khí cuối: " + weaponCombined + "   |   Thời gian: " + timeStr;
        String line3 = String.format("Chỉ số tổng kết:  HP %d  |  Giáp %d  |  Mana %d  |  Bonus Sát thương +%d",
                s.maxHp, s.maxArmor, s.maxMana, s.bonusDamage);

        int sy1 = divY + (int) Math.round(62 * k);
        drawCentered(g, line1, px, pw, sy1, STORY_TEXT, stFm);
        drawCentered(g, line2, px, pw, sy1 + (int) Math.round(28 * k), SUB_CYAN, stFm);
        drawCentered(g, line3, px, pw, sy1 + (int) Math.round(56 * k), TITLE_GOLD, stFm);

        // 4. Các nút bấm (Play Again, Credits, Main Menu) - vẽ trực tiếp component để tránh GameScreen đè environment
        for (GuiComponent comp : getComponents()) {
            if (comp != null && comp.isVisible()) {
                comp.render(g);
            }
        }
    }

    private void drawFloatingEmbers(Graphics2D g, Viewport v) {
        long now = System.currentTimeMillis();
        for (int i = 0; i < 18; i++) {
            double speed = 0.018 + (i % 5) * 0.006;
            double xFrac = ((i * 73 + 19) % 100) / 100.0;
            double yFrac = 1.0 - (((now * speed + i * 37.0) % 100.0) / 100.0);
            int ex = (int) Math.round(xFrac * v.w + Math.sin(now / 600.0 + i) * 14.0 * v.k);
            int ey = (int) Math.round(yFrac * v.h);
            int size = Math.max(2, (int) Math.round((2 + (i % 3)) * v.k));
            int alpha = (int) Math.round(70 + 110 * Math.sin(yFrac * Math.PI));
            g.setColor(new Color(255, 215, 110, Math.max(20, Math.min(200, alpha))));
            g.fillRect(ex, ey, size, size);
        }
    }

    private static void drawCentered(Graphics2D g, String text, int boxX, int boxW, int y, Color color, FontMetrics fm) {
        int x = boxX + (boxW - fm.stringWidth(text)) / 2;
        drawTextShadow(g, text, x, y, color, 2);
    }

    private static void drawTextShadow(Graphics2D g, String text, int x, int y, Color color, int shadow) {
        g.setColor(SHADOW);
        g.drawString(text, x + shadow, y + shadow);
        g.setColor(color);
        g.drawString(text, x, y);
    }

    private static String formatDuration(long ms) {
        if (ms <= 0L) return "00:00";
        long totalSec = ms / 1000L;
        long min = totalSec / 60L;
        long sec = totalSec % 60L;
        return String.format("%02d:%02d", min, sec);
    }
}
