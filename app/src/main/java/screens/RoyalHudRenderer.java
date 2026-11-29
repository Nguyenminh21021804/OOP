package screens;

import player.Player;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;

/**
 * Vẽ HUD phong cách Royal Gold Crest (khung tối viền vàng đồng đinh tán + huy hiệu icon nổi bên trái)
 * cho thanh Máu, Giáp và Mana của Player.
 */
final class RoyalHudRenderer {

    private static final Color OUTLINE = new Color(20, 12, 20);
    private static final Color PANEL_BG = new Color(22, 18, 26, 238);
    private static final Color GOLD_BORDER = new Color(212, 175, 55);
    private static final Color GOLD_STUD = new Color(255, 232, 140);
    private static final Color MEDALLION_BG = new Color(52, 42, 34);
    private static final Color BAR_TRACK = new Color(32, 26, 36);
    private static final Color BAR_TICK = new Color(18, 12, 22, 110);

    private static final Color HP_BASE = new Color(215, 42, 54);
    private static final Color HP_HI = new Color(255, 110, 120);
    private static final Color HP_LO = new Color(135, 18, 30);

    private static final Color ARMOR_BASE = new Color(136, 176, 206);
    private static final Color ARMOR_HI = new Color(205, 232, 248);
    private static final Color ARMOR_LO = new Color(75, 108, 138);

    private static final Color MANA_BASE = new Color(45, 130, 238);
    private static final Color MANA_HI = new Color(120, 202, 255);
    private static final Color MANA_LO = new Color(24, 68, 152);

    private static Font cachedUiSource;
    private static int cachedBarTenthPx = -1;
    private static Font cachedBarFont;

    private static final String[] HEART_PATTERN = {
        ".OO...OO.",
        "ORRO.ORRO",
        "ORHROORRO",
        "ORRRRRRRO",
        "ORRRRRRDO",
        ".ORRRRDO.",
        "..ORRDO..",
        "...ODO...",
        "....O...."
    };

    private static final String[] SHIELD_PATTERN = {
        ".OOOOOOO.",
        "OHBBBBBSO",
        "OHBWWWBSO",
        "OBBWWBBSO",
        "OBBBBBBSO",
        ".OBBBBSO.",
        ".OBBBSO..",
        "..OBSO...",
        "...OO...."
    };

    private static final String[] MANA_PATTERN = {
        "....O....",
        "...OCO...",
        "..OCHCO..",
        ".OCCHCCO.",
        "OCCHHHCCO",
        "OCCCCCDBO",
        ".OCCDDBO.",
        "..OCDBO..",
        "...OOO..."
    };

    static final BufferedImage HEART_ICON = buildIcon(HEART_PATTERN, false, false);
    static final BufferedImage SHIELD_ICON = buildIcon(SHIELD_PATTERN, true, false);
    static final BufferedImage MANA_ICON = buildIcon(MANA_PATTERN, false, true);

    private RoyalHudRenderer() {
    }

    /**
     * Vẽ toàn bộ bảng Máu / Giáp / Mana theo kiểu Royal Gold Crest và trả về tọa độ đáy Y
     * để PlayScreen căn các dòng thông báo ngay phía dưới.
     */
    static int render(Graphics2D g, Viewport v, Player player, Font uiFont) {
        double k = v.k;
        int baseX = (int) Math.round(14 * k);
        int baseY = (int) Math.round(v.offsetY + 14 * k);
        int border = Math.max(1, (int) Math.round(2 * k));

        int panelOffset = (int) Math.round(8 * k);
        int panelX = baseX + panelOffset;
        int panelW = (int) Math.round(224 * k);
        int panelH = (int) Math.round(98 * k);

        // Khung nền tối + viền ngoài + viền vàng đồng + 4 đinh tán góc
        g.setColor(OUTLINE);
        g.fillRect(panelX - border, baseY - border, panelW + border * 2, panelH + border * 2);
        g.setColor(PANEL_BG);
        g.fillRect(panelX, baseY, panelW, panelH);

        g.setColor(GOLD_BORDER);
        g.fillRect(panelX, baseY, panelW, border);
        g.fillRect(panelX, baseY + panelH - border, panelW, border);
        g.fillRect(panelX, baseY, border, panelH);
        g.fillRect(panelX + panelW - border, baseY, border, panelH);

        int stud = Math.max(2, (int) Math.round(4 * k));
        int studPad = Math.max(3, (int) Math.round(4 * k));
        g.setColor(GOLD_STUD);
        g.fillRect(panelX + studPad, baseY + studPad, stud, stud);
        g.fillRect(panelX + panelW - studPad - stud, baseY + studPad, stud, stud);
        g.fillRect(panelX + studPad, baseY + panelH - studPad - stud, stud, stud);
        g.fillRect(panelX + panelW - studPad - stud, baseY + panelH - studPad - stud, stud, stud);

        float targetPt = (uiFont != null) ? (float) Math.max(11, 13 * k) : (float) Math.max(11, 12 * k);
        int tenthPx = Math.round(targetPt * 10.0f);
        if (cachedBarFont == null || cachedUiSource != uiFont || cachedBarTenthPx != tenthPx) {
            cachedUiSource = uiFont;
            cachedBarTenthPx = tenthPx;
            cachedBarFont = (uiFont != null)
                    ? uiFont.deriveFont(Font.BOLD, tenthPx / 10.0f)
                    : new Font("Monospaced", Font.BOLD, Math.round(tenthPx / 10.0f));
        }
        g.setFont(cachedBarFont);

        int barX = baseX + (int) Math.round(28 * k);
        int barW = panelX + panelW - barX - (int) Math.round(10 * k);
        int barH = (int) Math.round(20 * k);
        int rowStep = (int) Math.round(30 * k);
        int rowY = baseY + (int) Math.round(10 * k);

        drawMedallionBar(g, baseX, rowY, barX, barW, barH, border, k,
                player.getHp(), player.getMaxHp(),
                HP_BASE, HP_HI, HP_LO, HEART_ICON,
                "HP " + player.getHp() + "/" + player.getMaxHp());

        drawMedallionBar(g, baseX, rowY + rowStep, barX, barW, barH, border, k,
                player.getArmor(), player.getMaxArmor(),
                ARMOR_BASE, ARMOR_HI, ARMOR_LO, SHIELD_ICON,
                "GIAP " + player.getArmor() + "/" + player.getMaxArmor());

        drawMedallionBar(g, baseX, rowY + rowStep * 2, barX, barW, barH, border, k,
                player.getMana(), player.getMaxMana(),
                MANA_BASE, MANA_HI, MANA_LO, MANA_ICON,
                "MP " + player.getMana() + "/" + player.getMaxMana());

        return baseY + panelH;
    }

    private static void drawMedallionBar(
            Graphics2D g,
            int medallionX,
            int barY,
            int barX,
            int barW,
            int barH,
            int border,
            double k,
            int val,
            int max,
            Color base,
            Color hi,
            Color lo,
            BufferedImage icon,
            String label
    ) {
        // 1. Thanh chỉ số có highlight trên và bóng dưới
        g.setColor(OUTLINE);
        g.fillRect(barX - border, barY - border, barW + border * 2, barH + border * 2);
        g.setColor(BAR_TRACK);
        g.fillRect(barX, barY, barW, barH);

        double ratio = (max > 0) ? Math.max(0.0, Math.min(1.0, (double) val / max)) : 0.0;
        int fillW = (int) Math.round(barW * ratio);
        if (fillW > 0) {
            int bevelH = Math.max(2, (int) Math.round(3.5 * k));
            g.setColor(base);
            g.fillRect(barX, barY, fillW, barH);
            g.setColor(hi);
            g.fillRect(barX, barY, fillW, Math.min(bevelH, barH));
            g.setColor(lo);
            g.fillRect(barX, barY + barH - Math.min(bevelH, barH), fillW, Math.min(bevelH, barH));
        }

        int tickW = Math.max(1, (int) Math.round(k));
        g.setColor(BAR_TICK);
        for (int i = 1; i <= 3; i++) {
            int tx = barX + (barW * i) / 4;
            g.fillRect(tx, barY, tickW, barH);
        }

        int textX = barX + (int) Math.round(8 * k);
        int textY = barY + (barH + g.getFontMetrics().getAscent() - g.getFontMetrics().getDescent()) / 2;
        int sh = Math.max(1, (int) Math.round(1.5 * k));
        g.setColor(OUTLINE);
        g.drawString(label, textX + sh, textY + sh);
        g.setColor(Color.WHITE);
        g.drawString(label, textX, textY);

        // 2. Huy hiệu icon viền vàng nổi ở mép trái
        int mPadY = Math.max(1, (int) Math.round(2 * k));
        int ms = barH + mPadY * 2;
        int my = barY - mPadY;
        g.setColor(OUTLINE);
        g.fillRect(medallionX - border, my - border, ms + border * 2, ms + border * 2);
        g.setColor(MEDALLION_BG);
        g.fillRect(medallionX, my, ms, ms);

        int goldStroke = Math.max(1, (int) Math.round(1.5 * k));
        g.setColor(GOLD_BORDER);
        g.fillRect(medallionX, my, ms, goldStroke);
        g.fillRect(medallionX, my + ms - goldStroke, ms, goldStroke);
        g.fillRect(medallionX, my, goldStroke, ms);
        g.fillRect(medallionX + ms - goldStroke, my, goldStroke, ms);

        int iconSize = Math.max(9, (int) Math.round(ms - 6 * k));
        int ix = medallionX + (ms - iconSize) / 2;
        int iy = my + (ms - iconSize) / 2;
        Object oldHint = g.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        g.drawImage(icon, ix, iy, iconSize, iconSize, null);
        if (oldHint != null) {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, oldHint);
        }
    }

    private static BufferedImage buildIcon(String[] pattern, boolean isShield, boolean isMana) {
        int h = pattern.length;
        int w = pattern[0].length();
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int row = 0; row < h; row++) {
            String line = pattern[row];
            for (int col = 0; col < w; col++) {
                char ch = line.charAt(col);
                if (ch == '.') continue;
                Color c = switch (ch) {
                    case 'O' -> OUTLINE;
                    case 'R' -> new Color(228, 46, 58);
                    case 'H' -> isMana ? new Color(175, 232, 255)
                            : (isShield ? new Color(190, 228, 250) : new Color(255, 168, 175));
                    case 'D' -> new Color(145, 22, 36);
                    case 'B' -> new Color(132, 184, 220);
                    case 'W' -> new Color(224, 246, 255);
                    case 'S' -> new Color(76, 114, 148);
                    case 'C' -> new Color(46, 148, 250);
                    default -> new Color(28, 64, 138);
                };
                img.setRGB(col, row, c.getRGB());
            }
        }
        return img;
    }
}
