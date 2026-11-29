package screens;

import de.gurkenlabs.litiengine.Game;
import de.gurkenlabs.litiengine.IUpdateable;
import de.gurkenlabs.litiengine.entities.CollisionBox;
import de.gurkenlabs.litiengine.entities.IEntity;
import de.gurkenlabs.litiengine.environment.Environment;
import de.gurkenlabs.litiengine.environment.tilemap.IMap;
import de.gurkenlabs.litiengine.environment.tilemap.IMapObject;
import de.gurkenlabs.litiengine.environment.tilemap.IMapObjectLayer;
import de.gurkenlabs.litiengine.gui.screens.GameScreen;
import de.gurkenlabs.litiengine.input.Input;
import de.gurkenlabs.litiengine.resources.Resources;
import entities.DemonBossEnemy;
import entities.Enemy;
import entities.EnemyFactory;
import entities.ManaOrbEntity;
import entities.MonsterType;
import entities.PlayableBoss;
import entities.SkillEffectEntity;
import entities.ZombieBossEnemy;
import entities.ranged.Projectile;
import entities.ranged.RangedEnemy;
import level.MapProgression;
import level.RoomData;
import player.Player;
import player.PlayerSkin;
import traps.ChestEntity;
import traps.MapHazardLoader;
import weapons.Bow;
import weapons.Spear;
import weapons.Staff;
import weapons.Sword;
import weapons.Weapon;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Màn chơi chính: nạp tuần tự toàn bộ các map .tmx theo đồ thị Stage 1 & Stage 2,
 * đặt player tại spawn_player hoặc cổng nối, khóa cổng khi còn quái và xác nhận khi qua map.
 */
public class PlayScreen extends GameScreen implements IUpdateable {
    public static final String NAME = "PLAY";

    private static final MonsterType[] DEFAULT_ENEMY_ROTATION = {
        MonsterType.ORC_WARRIOR,
        MonsterType.MASKED_ORC,
        MonsterType.ZOMBIE,
        MonsterType.TINY_ZOMBIE,
        MonsterType.CHORT,
        MonsterType.WOGOL,
        MonsterType.SKELET,
        MonsterType.DOC,
        MonsterType.IMP,
        MonsterType.ICE_ZOMBIE,
        MonsterType.LIZARD,
        MonsterType.ORC_SHAMAN,
        MonsterType.NECROMANCER
    };

    private List<String> mapFiles;
    private Player player;
    private final List<Enemy> activeBosses = new ArrayList<>();
    private final Map<String, CollisionBox> doorColliders = new LinkedHashMap<>();
    private final Map<String, Rectangle2D> doorRects = new LinkedHashMap<>();
    private final List<ChestEntity> activeChests = new ArrayList<>();
    private final Set<String> clearedMaps = new HashSet<>();
    private final Set<String> claimedChests = new HashSet<>();
    private final Set<String> passedMapsForEvolution = new HashSet<>();

    private int currentMapIndex = 0;
    private double mapWidth = 352.0;
    private double mapHeight = 208.0;
    private String loadError = null;

    private MapProgression.Transition pendingTransition = null;
    private String pendingDoorSource = null;
    private String suppressedDoor = null;
    private ChestEntity pendingChest = null;
    private String suppressedChestId = null;
    private boolean pendingEvolution = false;
    private int evolutionMilestoneCount = 0;
    private int lastRewardedEvolutionMilestone = 0;
    private boolean roomClearNotified = false;
    private boolean endingTriggered = false;
    private long runStartTimeMs = 0L;
    private long doorRetriggerCooldownUntilMs = 0L;
    private int lastAliveEnemies = 0;
    private String transientNotice = "";
    private long transientNoticeUntilMs = 0L;

    private double lastCamResW = -1.0;
    private double lastCamResH = -1.0;
    private double lastCamMapW = -1.0;
    private double lastCamMapH = -1.0;
    private final Map<Long, Font> derivedFontCache = new HashMap<>();
    private final ConcurrentLinkedQueue<Runnable> queuedUiActions = new ConcurrentLinkedQueue<>();

    private final Rectangle2D.Double nextMapButton = new Rectangle2D.Double();
    private final Rectangle2D.Double confirmYesButton = new Rectangle2D.Double();
    private final Rectangle2D.Double confirmNoButton = new Rectangle2D.Double();
    private final Rectangle2D.Double[] chestStatButtons = {
        new Rectangle2D.Double(),
        new Rectangle2D.Double(),
        new Rectangle2D.Double(),
        new Rectangle2D.Double()
    };
    private final Rectangle2D.Double[] evolutionCardButtons = {
        new Rectangle2D.Double(),
        new Rectangle2D.Double()
    };
    private Font uiFont;

    public PlayScreen() {
        super(NAME);
    }

    private Point2D getMouseInViewport(Point2D rawPt) {
        if (rawPt == null) return null;
        Viewport v = Viewport.current();
        var rc = Game.window().getRenderComponent();
        if (rc != null && rc.getWidth() > 0 && rc.getHeight() > 0) {
            double sx = v.w / rc.getWidth();
            double sy = v.h / rc.getHeight();
            if (Math.abs(sx - 1.0) > 0.005 || Math.abs(sy - 1.0) > 0.005) {
                return new Point2D.Double(rawPt.getX() * sx, rawPt.getY() * sy);
            }
        }
        return rawPt;
    }

    @Override
    protected void initializeComponents() {
        discoverMapFiles();
        try {
            uiFont = Resources.fonts().get("font/PeaberryBase.ttf");
        } catch (Exception e) {
            uiFont = null;
        }

        // Click chuột trái: đọc tọa độ trực tiếp từ MouseEvent quy đổi sang Viewport và xếp hàng xử lý trên Game.loop()
        Input.mouse().onPressed(e -> {
            if (Game.screens().current() != this) return;
            if (e.getButton() != MouseEvent.BUTTON1) return;

            Point2D raw = (e.getPoint() != null) ? e.getPoint() : Input.mouse().getLocation();
            Point2D mouse = getMouseInViewport(raw);
            if (mouse == null) return;

            if (pendingEvolution) {
                for (int i = 0; i < evolutionCardButtons.length; i++) {
                    if (evolutionCardButtons[i].contains(mouse)) {
                        final int slot = i;
                        queuedUiActions.add(() -> chooseEvolutionWeapon(slot));
                        return;
                    }
                }
                return;
            }

            if (pendingChest != null) {
                for (int i = 0; i < chestStatButtons.length; i++) {
                    if (chestStatButtons[i].contains(mouse)) {
                        final int choice = i;
                        queuedUiActions.add(() -> chooseChestStat(choice));
                        return;
                    }
                }
                return;
            }

            if (pendingTransition != null) {
                if (confirmYesButton.contains(mouse)) {
                    queuedUiActions.add(this::confirmPendingTransition);
                } else if (confirmNoButton.contains(mouse)) {
                    queuedUiActions.add(this::cancelPendingTransition);
                }
                return;
            }

            if (nextMapButton.contains(mouse)) {
                queuedUiActions.add(this::requestNextMapTransition);
            }
        });

        // Chuyển tiếp toàn bộ phím bấm cho modal (xử lý qua queuedUiActions để không khóa EDT) hoặc điều khiển Player
        Input.keyboard().onKeyPressed(e -> {
            if (Game.screens().current() != this) return;
            int code = e.getKeyCode();

            if (pendingEvolution) {
                if (code == KeyEvent.VK_1) {
                    queuedUiActions.add(() -> chooseEvolutionWeapon(0));
                } else if (code == KeyEvent.VK_2) {
                    queuedUiActions.add(() -> chooseEvolutionWeapon(1));
                }
                return;
            }

            if (pendingChest != null) {
                if (code == KeyEvent.VK_1) {
                    queuedUiActions.add(() -> chooseChestStat(0));
                } else if (code == KeyEvent.VK_2) {
                    queuedUiActions.add(() -> chooseChestStat(1));
                } else if (code == KeyEvent.VK_3) {
                    queuedUiActions.add(() -> chooseChestStat(2));
                } else if (code == KeyEvent.VK_4) {
                    queuedUiActions.add(() -> chooseChestStat(3));
                } else if (code == KeyEvent.VK_ESCAPE) {
                    queuedUiActions.add(this::dismissChestDialogWithoutClaiming);
                }
                return;
            }

            if (pendingTransition != null) {
                if (code == KeyEvent.VK_ENTER || code == KeyEvent.VK_Y) {
                    queuedUiActions.add(this::confirmPendingTransition);
                } else if (code == KeyEvent.VK_ESCAPE || code == KeyEvent.VK_N) {
                    queuedUiActions.add(this::cancelPendingTransition);
                }
                return;
            }

            if (code == KeyEvent.VK_ESCAPE) {
                queuedUiActions.add(() -> {
                    if (player != null) player.clearPressedKeys();
                    unloadActiveEnvironment();
                    Game.screens().display(MainMenuScreen.NAME);
                });
                return;
            }

            if (code == KeyEvent.VK_RIGHT) {
                queuedUiActions.add(this::requestNextMapTransition);
                return;
            }

            if (code == KeyEvent.VK_LEFT) {
                queuedUiActions.add(this::requestPrevMapTransition);
                return;
            }

            if (player != null) {
                player.handleKeyPressed(code);
            }
        });

        Input.keyboard().onKeyReleased(e -> {
            if (Game.screens().current() != this) return;
            if (player != null) {
                player.handleKeyReleased(e.getKeyCode());
            }
        });
    }

    @Override
    public void prepare() {
        super.prepare();
        discoverMapFiles();
        queuedUiActions.clear();
        currentMapIndex = 0;
        clearedMaps.clear();
        claimedChests.clear();
        passedMapsForEvolution.clear();
        pendingTransition = null;
        pendingDoorSource = null;
        suppressedDoor = null;
        pendingChest = null;
        suppressedChestId = null;
        pendingEvolution = false;
        evolutionMilestoneCount = 0;
        lastRewardedEvolutionMilestone = 0;
        roomClearNotified = false;
        endingTriggered = false;
        doorRetriggerCooldownUntilMs = 0L;
        runStartTimeMs = System.currentTimeMillis();
        transientNotice = "";
        transientNoticeUntilMs = 0L;
        Game.loop().attach(this);

        // Tạo lại Player mới mỗi lần bấm Start để nhận đúng nhân vật & 2 vũ khí vừa chọn
        player = null;
        if (!ensurePlayerReady()) {
            return;
        }
        loadMapByIndex(currentMapIndex);
    }

    private void discoverMapFiles() {
        if (mapFiles == null) {
            mapFiles = new ArrayList<>();
        } else {
            mapFiles.clear();
        }
        Collections.addAll(mapFiles, MapProgression.ORDERED_MAP_FILES);

        String[] roots = {
            "app/src/main/resources/maps",
            "src/main/resources/maps",
            "app/build/resources/main/maps",
            "build/resources/main/maps"
        };
        List<String> extraMaps = new ArrayList<>();
        for (String rootPath : roots) {
            File dir = new File(rootPath);
            if (!dir.exists() || !dir.isDirectory()) continue;
            File[] files = dir.listFiles((d, name) -> name.toLowerCase(Locale.ROOT).endsWith(".tmx"));
            if (files == null) continue;
            Arrays.sort(files, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
            for (File f : files) {
                if (f.length() <= 0) continue;
                String fn = f.getName();
                if (!mapFiles.contains(fn) && !extraMaps.contains(fn)) {
                    extraMaps.add(fn);
                }
            }
        }
        mapFiles.addAll(extraMaps);
    }

    private boolean ensurePlayerReady() {
        if (player != null) {
            player.clearPressedKeys();
            if (player.isDead()) {
                player.revive();
            }
            return true;
        }

        try {
            GameSelection sel = GameSelection.get();
            PlayerSkin chosenSkin = resolveSkin(sel.getHeroId());
            List<Weapon> chosenWeapons = buildSelectedWeapons(
                    sel.getPrimaryWeaponId(),
                    sel.getSecondaryWeaponId()
            );
            player = new Player(0, 0, chosenSkin, chosenWeapons);
            return true;
        } catch (Throwable ex) {
            loadError = "Loi khoi tao Player: " + ex.getClass().getSimpleName() + " - " + ex.getMessage();
            System.err.println("[PlayScreen] " + loadError);
            ex.printStackTrace();
            return false;
        }
    }

    @Override
    public void suspend() {
        super.suspend();
        Game.loop().detach(this);
        queuedUiActions.clear();
        pendingTransition = null;
        pendingDoorSource = null;
        suppressedDoor = null;
        pendingChest = null;
        suppressedChestId = null;
        pendingEvolution = false;
        if (player != null) {
            player.clearPressedKeys();
        }
        unloadActiveEnvironment();
    }

    private static PlayerSkin resolveSkin(String heroId) {
        PlayerSkin[] skins = PlayerSkin.values();
        if (skins.length == 0) {
            return PlayerSkin.KNIGHT_01;
        }
        int idx = 0;
        if (heroId != null) {
            switch (heroId.toLowerCase(Locale.ROOT)) {
                case "hero1" -> idx = 0;
                case "hero2" -> idx = 1;
                case "hero3" -> idx = 2;
                case "hero4" -> idx = 3;
                default -> idx = 0;
            }
        }
        return skins[Math.min(idx, skins.length - 1)];
    }

    private static List<Weapon> buildSelectedWeapons(String primaryId, String secondaryId) {
        List<Weapon> weapons = new ArrayList<>();
        Weapon w1 = createWeaponById(primaryId);
        if (w1 != null) {
            weapons.add(w1);
        }
        if (secondaryId != null && !secondaryId.equalsIgnoreCase(primaryId)) {
            Weapon w2 = createWeaponById(secondaryId);
            if (w2 != null) {
                weapons.add(w2);
            }
        }
        if (weapons.isEmpty()) {
            weapons.add(new Sword(1));
        }
        return weapons;
    }

    private static Weapon createWeaponById(String weaponId) {
        if (weaponId == null) return new Sword(1);
        return switch (weaponId.toLowerCase(Locale.ROOT)) {
            case "spear" -> new Spear(1);
            case "bow" -> new Bow(1);
            case "staff" -> new Staff(1);
            default -> new Sword(1);
        };
    }

    private String getCurrentMapFile() {
        if (mapFiles == null || mapFiles.isEmpty() || currentMapIndex < 0 || currentMapIndex >= mapFiles.size()) {
            return "";
        }
        return mapFiles.get(currentMapIndex);
    }

    private void showScreenNotice(String msg, long durationMs) {
        transientNotice = (msg != null) ? msg : "";
        transientNoticeUntilMs = System.currentTimeMillis() + Math.max(500L, durationMs);
    }

    private String getActiveScreenNotice() {
        if (transientNotice != null && !transientNotice.isEmpty() && System.currentTimeMillis() <= transientNoticeUntilMs) {
            return transientNotice;
        }
        return "";
    }

    public int countAliveEnemies() {
        Environment env = Game.world().environment();
        if (env == null) return 0;
        int alive = 0;
        for (IEntity entity : env.getEntities()) {
            if (entity instanceof Enemy enemy && !enemy.isDead()) {
                alive++;
            }
        }
        return alive;
    }

    private boolean hasActiveModal() {
        return pendingTransition != null || pendingChest != null || pendingEvolution;
    }

    public boolean isChestDialogOpen() {
        return pendingChest != null;
    }

    public boolean isEvolutionDialogOpen() {
        return pendingEvolution;
    }

    public List<ChestEntity> getActiveChests() {
        return Collections.unmodifiableList(activeChests);
    }

    private boolean hasEvolvableWeapon() {
        if (player == null) return false;
        for (Weapon w : player.getWeaponArsenal()) {
            if (w != null && w.canEvolve()) {
                return true;
            }
        }
        return false;
    }

    private void syncDoorLockState(boolean notifyOnClear) {
        int alive = countAliveEnemies();
        lastAliveEnemies = alive;
        boolean unlocked = (alive == 0);
        for (CollisionBox box : doorColliders.values()) {
            box.setCollision(!unlocked);
        }
        String curMap = getCurrentMapFile();
        if (unlocked) {
            boolean hasUnclaimedChest = revealChests();
            if (!curMap.isEmpty()) {
                clearedMaps.add(curMap);
            }
            if (notifyOnClear && !roomClearNotified) {
                roomClearNotified = true;
                String msg = hasUnclaimedChest
                        ? "Đã hạ hết quái! Rương thưởng & cửa sang map mới đã mở."
                        : "Đã hạ hết quái! Cửa sang map tiếp theo đã mở.";
                showScreenNotice(msg, 2800L);
            }
        }
    }

    private boolean revealChests() {
        boolean hasUnclaimed = false;
        for (ChestEntity chest : activeChests) {
            boolean alreadyClaimed = claimedChests.contains(chest.getChestId());
            if (!chest.isRevealed()) {
                chest.reveal(alreadyClaimed);
            }
            if (!chest.isClaimed()) {
                hasUnclaimed = true;
            }
        }
        return hasUnclaimed;
    }

    public boolean areDoorsUnlocked() {
        return countAliveEnemies() == 0;
    }

    public void requestNextMapTransition() {
        requestDirectionalTransition(true);
    }

    public void requestPrevMapTransition() {
        requestDirectionalTransition(false);
    }

    private void requestDirectionalTransition(boolean forward) {
        if (mapFiles == null || mapFiles.isEmpty() || hasActiveModal()) return;
        if (player != null && player.isDead()) return;

        int alive = countAliveEnemies();
        if (alive > 0) {
            showScreenNotice("Phải tiêu diệt hết quái (" + alive + " con) mới được qua map!", 2400L);
            return;
        }

        String curMap = getCurrentMapFile();
        MapProgression.Transition tr = forward
                ? MapProgression.getNextTransition(curMap)
                : MapProgression.getPrevTransition(curMap);

        if (tr == null) {
            if (!forward) {
                showScreenNotice("Đây là phòng đầu tiên!", 1800L);
                return;
            }
            int nextIdx = (currentMapIndex + 1) % mapFiles.size();
            tr = new MapProgression.Transition(mapFiles.get(nextIdx), "west", "door_east");
        }
        openTransitionConfirm(tr, null);
    }

    private void openTransitionConfirm(MapProgression.Transition tr, String sourceDoor) {
        if (tr == null || hasActiveModal()) return;
        pendingTransition = tr;
        pendingDoorSource = sourceDoor;
        if (player != null) {
            player.clearPressedKeys();
        }
    }

    public boolean isEndingTriggered() {
        return endingTriggered;
    }

    public void confirmPendingTransition() {
        MapProgression.Transition tr = pendingTransition;
        pendingTransition = null;
        pendingDoorSource = null;
        if (tr == null) return;

        doorRetriggerCooldownUntilMs = 0L;
        String completedMap = getCurrentMapFile();
        if (!completedMap.isEmpty()) {
            passedMapsForEvolution.add(completedMap);
            clearedMaps.add(completedMap);
        }

        if (MapProgression.isEndingTarget(tr.targetMap())) {
            openEndingScreen();
            return;
        }

        int passedCount = passedMapsForEvolution.size();
        boolean triggerEvolution = (passedCount > 0
                && passedCount % 2 == 0
                && passedCount > lastRewardedEvolutionMilestone
                && hasEvolvableWeapon());

        loadMapByName(tr.targetMap(), tr.entrySide());

        if (triggerEvolution && hasEvolvableWeapon()) {
            lastRewardedEvolutionMilestone = passedCount;
            evolutionMilestoneCount = passedCount;
            pendingEvolution = true;
            if (player != null) {
                player.clearPressedKeys();
            }
        }
    }

    private void openEndingScreen() {
        endingTriggered = true;
        if (player != null) {
            player.clearPressedKeys();
            List<Weapon> arsenal = player.getWeaponArsenal();
            String w1 = (arsenal.size() >= 1 && arsenal.get(0) != null) ? arsenal.get(0).getName() : "None";
            String w2 = (arsenal.size() >= 2 && arsenal.get(1) != null) ? arsenal.get(1).getName() : "";
            long elapsed = (runStartTimeMs > 0L) ? Math.max(0L, System.currentTimeMillis() - runStartTimeMs) : 0L;
            EndingScreen.setRunSummary(new EndingScreen.RunSummary(
                    player.getSkin().getDisplayName(),
                    player.getSkin().getRoleLabel(),
                    w1,
                    w2,
                    player.getMaxHp(),
                    player.getMaxArmor(),
                    player.getMaxMana(),
                    player.getBonusDamage(),
                    Math.max(clearedMaps.size(), passedMapsForEvolution.size()),
                    elapsed
            ));
        }
        unloadActiveEnvironment();
        if (Game.screens().get(EndingScreen.NAME) != null) {
            Game.screens().display(EndingScreen.NAME);
        }
    }

    public void cancelPendingTransition() {
        String srcDoor = pendingDoorSource;
        pendingTransition = null;
        pendingDoorSource = null;
        doorRetriggerCooldownUntilMs = System.currentTimeMillis() + 250L;
        if (srcDoor != null) {
            suppressedDoor = srcDoor;
            nudgePlayerAwayFromDoor(srcDoor);
        }
    }

    private void openChestStatDialog(ChestEntity chest) {
        if (chest == null || !chest.isInteractable() || hasActiveModal()) return;
        pendingChest = chest;
        if (player != null) {
            player.clearPressedKeys();
        }
    }

    public boolean chooseChestStat(int choiceIndex) {
        if (pendingChest == null || player == null) return false;
        String rewardMsg;
        switch (choiceIndex) {
            case 0 -> {
                player.upgradeMaxHp(1);
                rewardMsg = "Rương kho báu: +1 HP tối đa!";
            }
            case 1 -> {
                player.upgradeMaxArmor(1);
                rewardMsg = "Rương kho báu: +1 Giáp tối đa!";
            }
            case 2 -> {
                player.upgradeMaxMana(30);
                rewardMsg = "Rương kho báu: +30 Mana tối đa!";
            }
            case 3 -> {
                player.upgradeBonusDamage(1);
                rewardMsg = "Rương kho báu: +1 Sát thương vũ khí!";
            }
            default -> {
                return false;
            }
        }
        pendingChest.markOpened();
        claimedChests.add(pendingChest.getChestId());
        pendingChest = null;
        suppressedChestId = null;
        showScreenNotice(rewardMsg, 2600L);
        return true;
    }

    private void dismissChestDialogWithoutClaiming() {
        if (pendingChest == null) return;
        suppressedChestId = pendingChest.getChestId();
        pendingChest = null;
    }

    public boolean chooseEvolutionWeapon(int slotIndex) {
        if (!pendingEvolution || player == null) return false;
        List<Weapon> arsenal = player.getWeaponArsenal();
        if (slotIndex < 0 || slotIndex >= arsenal.size()) return false;

        Weapon chosen = arsenal.get(slotIndex);
        if (chosen == null || !chosen.canEvolve()) {
            showScreenNotice("Vũ khí này đã đạt cấp tối đa!", 1800L);
            return false;
        }
        chosen.evolve();
        pendingEvolution = false;
        showScreenNotice("Đã tiến hóa vũ khí: " + chosen.getName() + "!", 2800L);
        return true;
    }

    private void nudgePlayerAwayFromDoor(String doorName) {
        if (player == null) return;
        Rectangle2D rect = doorRects.get(doorName);
        if (rect == null) return;

        Rectangle2D foot = player.getHitbox().getFootBox();
        if (!growRect(rect, 6.0).intersects(foot)) return;

        double targetX = foot.getCenterX();
        double targetY = foot.getCenterY();
        String lower = doorName.toLowerCase(Locale.ROOT);
        if (lower.contains("east")) {
            targetX = rect.getMinX() - 12.0;
        } else if (lower.contains("west")) {
            targetX = rect.getMaxX() + 12.0;
        } else if (lower.contains("north")) {
            targetY = rect.getMaxY() + 12.0;
        } else if (lower.contains("south")) {
            targetY = rect.getMinY() - 12.0;
        } else {
            double vx = (mapWidth / 2.0) - foot.getCenterX();
            double vy = (mapHeight / 2.0) - foot.getCenterY();
            double len = Math.hypot(vx, vy);
            if (len > 0.001) {
                targetX += (vx / len) * 10.0;
                targetY += (vy / len) * 10.0;
            }
        }
        player.setLocation(
                player.getX() + (targetX - foot.getCenterX()),
                player.getY() + (targetY - foot.getCenterY())
        );
    }

    @Override
    public void update() {
        if (Game.screens().current() != null && Game.screens().current() != this) return;

        Runnable uiAction;
        while ((uiAction = queuedUiActions.poll()) != null) {
            try {
                uiAction.run();
            } catch (Throwable ex) {
                System.err.println("[PlayScreen] Loi xu ly thao tac UI: " + ex.getMessage());
                ex.printStackTrace();
            }
            if (Game.screens().current() != null && Game.screens().current() != this) {
                return;
            }
        }

        if (player == null || player.isDead() || Game.world().environment() == null) return;

        syncDoorLockState(true);
        if (lastAliveEnemies > 0 || hasActiveModal()) {
            return;
        }

        Rectangle2D foot = player.getHitbox().getFootBox();
        if (suppressedChestId != null) {
            boolean stillTouchingSuppressed = false;
            for (ChestEntity c : activeChests) {
                if (suppressedChestId.equals(c.getChestId()) && c.getTouchBox().intersects(foot)) {
                    stillTouchingSuppressed = true;
                    break;
                }
            }
            if (!stillTouchingSuppressed) {
                suppressedChestId = null;
            }
        }

        for (ChestEntity chest : activeChests) {
            if (!chest.isInteractable() || chest.getChestId().equals(suppressedChestId)) continue;
            if (chest.getTouchBox().intersects(foot)) {
                openChestStatDialog(chest);
                return;
            }
        }

        String curMap = getCurrentMapFile();
        if (curMap.isEmpty()) return;

        if (suppressedDoor != null) {
            Rectangle2D supRect = doorRects.get(suppressedDoor);
            if (supRect == null || !growRect(supRect, 6.0).intersects(foot)) {
                suppressedDoor = null;
            }
        }

        if (System.currentTimeMillis() < doorRetriggerCooldownUntilMs) {
            return;
        }

        for (Map.Entry<String, Rectangle2D> entry : doorRects.entrySet()) {
            String doorName = entry.getKey();
            if (doorName.equals(suppressedDoor)) continue;

            MapProgression.Transition tr = MapProgression.getDoorTransition(curMap, doorName);
            if (tr == null) continue;

            if (growRect(entry.getValue(), 3.0).intersects(foot)) {
                openTransitionConfirm(tr, doorName);
                break;
            }
        }
    }

    private static Rectangle2D growRect(Rectangle2D r, double margin) {
        return new Rectangle2D.Double(
                r.getX() - margin,
                r.getY() - margin,
                r.getWidth() + margin * 2.0,
                r.getHeight() + margin * 2.0
        );
    }

    private void unloadActiveEnvironment() {
        activeBosses.clear();
        activeChests.clear();
        doorColliders.clear();
        doorRects.clear();
        roomClearNotified = false;
        lastAliveEnemies = 0;
        Environment activeEnv = Game.world().environment();
        if (activeEnv != null) {
            for (IEntity entity : new ArrayList<>(activeEnv.getEntities())) {
                if ((entity instanceof Enemy || entity instanceof Projectile
                        || entity instanceof SkillEffectEntity || entity instanceof ManaOrbEntity)
                        && entity instanceof IUpdateable up) {
                    Game.loop().detach(up);
                }
            }
        }
        RoomData.setCurrent(null);
        if (activeEnv != null) {
            Game.world().unloadEnvironment();
        }
    }

    private void loadMapByName(String mapFileName, String entrySide) {
        if (mapFiles == null || mapFiles.isEmpty()) return;
        int idx = mapFiles.indexOf(mapFileName);
        if (idx < 0) {
            for (int i = 0; i < mapFiles.size(); i++) {
                if (mapFiles.get(i).equalsIgnoreCase(mapFileName)) {
                    idx = i;
                    break;
                }
            }
        }
        if (idx < 0) {
            idx = 0;
        }
        loadMapByIndex(idx, entrySide);
    }

    private void loadMapByIndex(int index) {
        loadMapByIndex(index, null);
    }

    private void loadMapByIndex(int index, String entrySide) {
        unloadActiveEnvironment();
        pendingTransition = null;
        pendingDoorSource = null;
        suppressedDoor = null;
        loadError = null;

        if (mapFiles == null || mapFiles.isEmpty()) {
            loadError = "Khong tim thay file map .tmx nao trong maps/";
            return;
        }
        if (index < 0 || index >= mapFiles.size()) {
            index = 0;
        }
        currentMapIndex = index;

        if (!ensurePlayerReady()) {
            return;
        }

        String mapFileName = mapFiles.get(index);
        String mapPath = "maps/" + mapFileName;
        try {
            IMap map = Resources.maps().get(mapPath);
            if (map == null) {
                loadError = "Khong tim thay file: " + mapPath;
                System.err.println("[PlayScreen] " + loadError);
                return;
            }

            mapWidth = map.getSizeInPixels().getWidth();
            mapHeight = map.getSizeInPixels().getHeight();

            Environment env = new Environment(map);
            List<Rectangle2D> wallRects = new ArrayList<>();
            RoomData room = RoomData.load("/" + mapPath);
            Map<String, MapProgression.Transition> linkedDoors = MapProgression.getDoorsFor(mapFileName);

            double spawnX = mapWidth / 2.0 - player.getWidth() / 2.0;
            double spawnY = mapHeight / 2.0 - player.getHeight() / 2.0;

            for (IMapObjectLayer layer : map.getMapObjectLayers()) {
                for (IMapObject obj : layer.getMapObjects()) {
                    String name = (obj.getName() != null) ? obj.getName() : "";
                    if ("collision".equalsIgnoreCase(name)) {
                        if (obj.getWidth() > 0 && obj.getHeight() > 0) {
                            CollisionBox box = new CollisionBox();
                            box.setLocation(obj.getX(), obj.getY());
                            box.setWidth(obj.getWidth());
                            box.setHeight(obj.getHeight());
                            box.setCollisionBoxWidth(obj.getWidth());
                            box.setCollisionBoxHeight(obj.getHeight());
                            box.setCollision(true);
                            env.add(box);
                            wallRects.add(new Rectangle2D.Double(obj.getX(), obj.getY(), obj.getWidth(), obj.getHeight()));
                        }
                    } else if ("spawn_player".equalsIgnoreCase(name)) {
                        spawnX = obj.getX() - player.getWidth() / 2.0;
                        spawnY = obj.getY() - player.getHeight();
                    }
                }
            }

            // Nạp cửa từ RoomData để bảo toàn đúng bounding box cho cửa bị xoay (ví dụ door_south -90°)
            if (room != null) {
                for (Map.Entry<String, Rectangle2D> entry : room.getDoors().entrySet()) {
                    String doorName = entry.getKey();
                    Rectangle2D r = entry.getValue();
                    if (r.getWidth() <= 0 || r.getHeight() <= 0) continue;

                    CollisionBox box = new CollisionBox();
                    box.setLocation(r.getX(), r.getY());
                    box.setWidth(r.getWidth());
                    box.setHeight(r.getHeight());
                    box.setCollisionBoxWidth(r.getWidth());
                    box.setCollisionBoxHeight(r.getHeight());
                    box.setCollision(true);
                    env.add(box);

                    if (linkedDoors.containsKey(doorName)) {
                        doorColliders.put(doorName, box);
                        doorRects.put(doorName, r);
                    } else {
                        wallRects.add(r);
                    }
                }
            }

            MapHazardLoader.LoadResult hazards = MapHazardLoader.loadHazards(
                    mapFileName, env, player, wallRects
            );
            player.setMapPits(hazards.pits);

            if (room != null) {
                room.setPits(hazards.pits);
                room.setTraps(hazards.traps);
                RoomData.setCurrent(room);
            }

            suppressedDoor = placePlayerAtEntry(entrySide, room, spawnX, spawnY);
            nudgeOutOfHazards(wallRects, hazards.pits, hazards.traps);
            player.recordSafePosition();

            player.clearPressedKeys();
            if (player.isDead()) {
                player.revive();
            } else {
                player.triggerSpawn();
            }

            env.add(player);
            int enemyCount = 0;
            boolean alreadyCleared = clearedMaps.contains(mapFileName);
            if (!alreadyCleared) {
                enemyCount = spawnMapEnemies(mapPath, env, hazards, room);
                if (enemyCount == 0) {
                    clearedMaps.add(mapFileName);
                }
            }
            spawnRoomChests(mapFileName, env, hazards, room, !alreadyCleared && enemyCount > 0);
            Game.world().loadEnvironment(env);
            syncDoorLockState(false);

            if (Game.world().camera() != null) {
                Game.world().camera().setClampToMap(false);
                lastCamResW = -1.0;
                updateCamera();
            }

            System.out.println("[PlayScreen] Loaded " + mapPath
                    + " (" + (int) mapWidth + "x" + (int) mapHeight
                    + "), colliders=" + wallRects.size()
                    + ", linkedDoors=" + doorRects.size()
                    + ", traps=" + hazards.trapCount
                    + ", pits=" + hazards.pits.size()
                    + ", enemies=" + enemyCount);
        } catch (Exception ex) {
            loadError = "Loi nap " + mapPath + ": " + ex.getMessage();
            ex.printStackTrace();
        }
    }

    private String placePlayerAtEntry(String entrySide, RoomData room, double defaultX, double defaultY) {
        if (entrySide != null && !entrySide.isBlank()) {
            String doorName = "door_" + entrySide.toLowerCase(Locale.ROOT);
            Rectangle2D rect = doorRects.get(doorName);
            if (rect == null && room != null) {
                rect = room.getDoors().get(doorName);
            }
            if (rect != null) {
                double margin = 12.0;
                double targetX = rect.getCenterX();
                double targetY = rect.getCenterY();
                switch (entrySide.toLowerCase(Locale.ROOT)) {
                    case "west" -> targetX = rect.getMaxX() + margin;
                    case "east" -> targetX = rect.getMinX() - margin;
                    case "north" -> targetY = rect.getMaxY() + margin;
                    case "south" -> targetY = rect.getMinY() - margin;
                    default -> { }
                }
                player.setLocation(targetX - player.getWidth() / 2.0, targetY - player.getHeight());
                Rectangle2D foot = player.getHitbox().getFootBox();
                player.setLocation(
                        player.getX() + (targetX - foot.getCenterX()),
                        player.getY() + (targetY - foot.getCenterY())
                );
                return doorName;
            }
        }
        player.setLocation(defaultX, defaultY);
        return null;
    }

    private int spawnMapEnemies(String mapPath, Environment env, MapHazardLoader.LoadResult hazards, RoomData preloadedRoom) {
        try {
            RoomData room = (preloadedRoom != null) ? preloadedRoom : RoomData.load("/" + mapPath);
            if (hazards != null) {
                room.setPits(hazards.pits);
                room.setTraps(hazards.traps);
            }
            RoomData.setCurrent(room);

            GamePlayScreen.loadAllMonsterSprites();
            RangedEnemy.DISTANCE_SCALE = 0.35;
            RangedEnemy.SPEED_SCALE = 0.5;

            int difficultyTier = MapProgression.getDifficultyTier(mapPath);
            double hpMult = MapProgression.getEnemyHpMultiplier(difficultyTier);
            int bonusDmg = MapProgression.getEnemyBonusDamage(difficultyTier);
            double spdMult = MapProgression.getEnemySpeedMultiplier(difficultyTier);
            double cdScale = MapProgression.getEnemyCooldownScale(difficultyTier);

            int spawned = 0;

            for (RoomData.Spawn bs : room.getBossSpawns()) {
                Enemy boss = createBossByMonsterName(bs.monster, mapPath);
                if (boss instanceof DemonBossEnemy db) {
                    db.configureForMapArena();
                    db.applyMapDifficulty(difficultyTier);
                } else if (boss instanceof ZombieBossEnemy zb) {
                    zb.configureForMapArena();
                    zb.applyMapDifficulty(difficultyTier);
                }
                placeEnemySafely(boss, bs.x, bs.y, room);
                env.add(boss);
                activeBosses.add(boss);
                spawned++;
            }

            int unnamedIdx = 0;
            for (RoomData.Spawn s : room.getEnemySpawns()) {
                boolean hasExplicit = s.monster != null && !s.monster.trim().isEmpty();
                MonsterType type = hasExplicit
                        ? EnemyFactory.typeOrDefault(s.monster, MonsterType.ORC_WARRIOR)
                        : DEFAULT_ENEMY_ROTATION[unnamedIdx++ % DEFAULT_ENEMY_ROTATION.length];
                boolean elite = "elite".equalsIgnoreCase(s.variant);

                try {
                    if (type == MonsterType.BIG_DEMON) {
                        DemonBossEnemy boss = new DemonBossEnemy();
                        boss.configureForMapArena();
                        boss.applyMapDifficulty(difficultyTier);
                        placeEnemySafely(boss, s.x, s.y, room);
                        env.add(boss);
                        activeBosses.add(boss);
                        spawned++;
                    } else if (type == MonsterType.BIG_ZOMBIE) {
                        ZombieBossEnemy boss = new ZombieBossEnemy();
                        boss.configureForMapArena();
                        boss.applyMapDifficulty(difficultyTier);
                        placeEnemySafely(boss, s.x, s.y, room);
                        env.add(boss);
                        activeBosses.add(boss);
                        spawned++;
                    } else {
                        Enemy enemy = EnemyFactory.create(type, elite);
                        int baseMapHp = (type.getRole() == MonsterType.Role.RANGED)
                                ? Math.max(10, (int) Math.round(type.getMaxHealth() * 0.25))
                                : type.getMaxHealth();
                        int tierBaseHp = elite ? (int) Math.round(baseMapHp * 1.7) : baseMapHp;
                        int scaledHp = (int) Math.round(tierBaseHp * hpMult);
                        int baseMapDmg = Math.max(1, (int) Math.round(type.getDamage() / 5.0));
                        int scaledDmg = (elite ? (baseMapDmg + 1) : baseMapDmg) + bonusDmg;
                        enemy.scaleForMap(scaledHp, scaledDmg);
                        enemy.scaleMoveAndAttack(spdMult, cdScale);
                        placeEnemySafely(enemy, s.x, s.y, room);
                        env.add(enemy);
                        spawned++;
                    }
                } catch (UnsupportedOperationException ex) {
                    System.err.println("[PlayScreen] Bo qua quai " + type + ": " + ex.getMessage());
                }
            }
            return spawned;
        } catch (Exception ex) {
            System.err.println("[PlayScreen] Loi spawn quai cho " + mapPath + ": " + ex.getMessage());
            return 0;
        }
    }

    private void spawnRoomChests(
            String mapFileName,
            Environment env,
            MapHazardLoader.LoadResult hazards,
            RoomData room,
            boolean needFallbackChest
    ) {
        if (hazards != null && !hazards.chestSpawns.isEmpty()) {
            for (MapHazardLoader.ChestSpawn cs : hazards.chestSpawns) {
                Point2D pos = findSafeChestLocation(cs.x, cs.topY, cs.width, cs.height, room);
                ChestEntity chest = new ChestEntity(
                        cs.id, pos.getX(), pos.getY(), cs.width, cs.height, cs.fallbackFrames
                );
                env.add(chest);
                activeChests.add(chest);
            }
        } else if (needFallbackChest) {
            double cx = mapWidth / 2.0 - 8.0;
            double cy = mapHeight / 2.0 - 8.0;
            Point2D pos = findSafeChestLocation(cx, cy, 16.0, 16.0, room);
            ChestEntity fallback = new ChestEntity(
                    mapFileName + "#reward_chest", pos.getX(), pos.getY(), 16.0, 16.0, null
            );
            env.add(fallback);
            activeChests.add(fallback);
        }
    }

    private static Point2D findSafeChestLocation(double x, double y, double w, double h, RoomData room) {
        if (room == null) {
            return new Point2D.Double(x, y);
        }
        Rectangle2D desired = new Rectangle2D.Double(x + 2, y + 2, Math.max(4, w - 4), Math.max(4, h - 4));
        if (!room.isHazardOrBlocked(desired)) {
            return new Point2D.Double(x, y);
        }
        for (int radius = 8; radius <= 64; radius += 8) {
            for (int i = 0; i < 16; i++) {
                double ang = (2.0 * Math.PI * i) / 16.0;
                double cx = x + Math.cos(ang) * radius;
                double cy = y + Math.sin(ang) * radius;
                Rectangle2D candidate = new Rectangle2D.Double(cx + 2, cy + 2, Math.max(4, w - 4), Math.max(4, h - 4));
                if (!room.isHazardOrBlocked(candidate)) {
                    return new Point2D.Double(cx, cy);
                }
            }
        }
        return new Point2D.Double(x, y);
    }

    /** Đặt quái tại (x, y); nếu vị trí đó vướng tường hoặc bẫy/hố thì dịch ra điểm an toàn gần nhất. */
    private static void placeEnemySafely(Enemy enemy, double x, double y, RoomData room) {
        if (room == null) {
            enemy.placeFeetAt(x, y);
            return;
        }
        double fw = enemy.getFootWidth();
        double fh = enemy.getFootHeight();
        double pad = 4.0;
        Rectangle2D desired = new Rectangle2D.Double(x - fw / 2.0 - pad, y - fh / 2.0 - pad, fw + pad * 2.0, fh + pad * 2.0);
        if (!room.isHazardOrBlocked(desired)) {
            enemy.placeFeetAt(x, y);
            return;
        }
        for (int radius = 8; radius <= 48; radius += 8) {
            for (int i = 0; i < 16; i++) {
                double ang = (2.0 * Math.PI * i) / 16.0;
                double cx = x + Math.cos(ang) * radius;
                double cy = y + Math.sin(ang) * radius;
                Rectangle2D candidate = new Rectangle2D.Double(cx - fw / 2.0 - pad, cy - fh / 2.0 - pad, fw + pad * 2.0, fh + pad * 2.0);
                if (!room.isHazardOrBlocked(candidate)) {
                    enemy.placeFeetAt(cx, cy);
                    return;
                }
            }
        }
        enemy.placeFeetAt(x, y);
    }

    private Enemy createBossByMonsterName(String monsterName, String mapPath) {
        if (monsterName != null && !monsterName.trim().isEmpty()) {
            String key = monsterName.trim().toUpperCase(Locale.ROOT);
            if ("BIG_ZOMBIE".equals(key)) {
                return new ZombieBossEnemy();
            }
            if ("BIG_DEMON".equals(key)) {
                return new DemonBossEnemy();
            }
        }
        if (mapPath != null && mapPath.toLowerCase(Locale.ROOT).contains("stage2")) {
            return new ZombieBossEnemy();
        }
        return new DemonBossEnemy();
    }

    private void nudgeOutOfHazards(List<Rectangle2D> wallRects, List<Rectangle2D> pitRects, List<Rectangle2D> trapRects) {
        double centerX = mapWidth / 2.0;
        double centerY = mapHeight / 2.0;

        for (int attempt = 0; attempt < 24; attempt++) {
            boolean blocked = false;
            for (Rectangle2D wall : wallRects) {
                if (player.getHitbox().intersectsFoot(wall)) {
                    blocked = true;
                    break;
                }
            }
            if (!blocked) {
                for (Rectangle2D pit : pitRects) {
                    if (player.getHitbox().intersectsFoot(pit)) {
                        blocked = true;
                        break;
                    }
                }
            }
            if (!blocked && trapRects != null) {
                for (Rectangle2D trap : trapRects) {
                    if (player.getHitbox().intersectsFoot(trap)) {
                        blocked = true;
                        break;
                    }
                }
            }
            if (!blocked) return;

            double vx = centerX - (player.getX() + player.getWidth() / 2.0);
            double vy = centerY - (player.getY() + player.getHeight() / 2.0);
            double len = Math.hypot(vx, vy);
            if (len < 0.001) return;

            player.setLocation(player.getX() + (vx / len) * 4.0, player.getY() + (vy / len) * 4.0);
        }
    }

    private void updateCamera() {
        if (Game.world().camera() == null || Game.window().getResolution() == null) return;

        double resW = Game.window().getResolution().getWidth();
        double resH = Game.window().getResolution().getHeight();
        if (resW <= 0 || resH <= 0 || mapWidth <= 0 || mapHeight <= 0) return;

        if (Math.abs(resW - lastCamResW) < 0.5
                && Math.abs(resH - lastCamResH) < 0.5
                && Math.abs(mapWidth - lastCamMapW) < 0.5
                && Math.abs(mapHeight - lastCamMapH) < 0.5) {
            return;
        }
        lastCamResW = resW;
        lastCamResH = resH;
        lastCamMapW = mapWidth;
        lastCamMapH = mapHeight;

        double targetRenderScale = Math.min(resW / mapWidth, resH / mapHeight);

        float curZoom = Game.world().camera().getZoom();
        float curRenderScale = Game.world().camera().getRenderScale();
        float baseScale = (curZoom > 0.0001f && curRenderScale > 0.0001f)
                ? (curRenderScale / curZoom)
                : Game.graphics().getBaseRenderScale();
        if (baseScale <= 0.0001f) {
            baseScale = 1.0f;
        }

        float finalZoom = (float) (targetRenderScale / baseScale);
        Game.world().camera().setZoom(finalZoom, 0);
        Game.world().camera().setFocus(mapWidth / 2.0, mapHeight / 2.0);
        Game.world().camera().updateFocus();
    }

    private Font deriveUiFont(int style, double size) {
        int tenthPx = (int) Math.max(100L, Math.round(size * 10.0));
        long key = (((long) style) << 32) | (tenthPx & 0xFFFFFFFFL);
        return derivedFontCache.computeIfAbsent(key, k -> {
            float px = tenthPx / 10.0f;
            if (uiFont != null) {
                return uiFont.deriveFont(style, px);
            }
            return new Font("Dialog", style, Math.round(px));
        });
    }

    @Override
    public void render(Graphics2D g) {
        Viewport v = Viewport.current();

        g.setColor(Color.BLACK);
        g.fillRect(0, 0, (int) Math.ceil(v.w), (int) Math.ceil(v.h));

        if (loadError == null) {
            updateCamera();
            super.render(g);
        } else {
            g.setColor(Color.RED);
            g.setFont(deriveUiFont(Font.BOLD, 16));
            g.drawString(loadError, 24, 90);
        }

        drawTopOverlay(g, v);

        if (player != null) {
            drawHud(g, v);
            if (player.isDead()) {
                drawLoseOverlay(g, v);
            }
        }

        if (pendingEvolution) {
            drawWeaponEvolutionDialog(g, v);
        } else if (pendingChest != null) {
            drawChestStatDialog(g, v);
        } else if (pendingTransition != null) {
            drawTransitionConfirmDialog(g, v);
        }
    }

    private void drawTopOverlay(Graphics2D g, Viewport v) {
        double k = v.k;
        int pad = (int) Math.round(14 * k);
        int topY = (int) Math.round(v.offsetY + 14 * k);

        Font labelFont = deriveUiFont(Font.BOLD, Math.max(12, 13 * k));
        g.setFont(labelFont);
        FontMetrics fm = g.getFontMetrics();
        int barH = (int) Math.round(34 * k);

        int alive = lastAliveEnemies;
        String enemyTag = (alive > 0) ? (" | Quái: " + alive) : " | CLEAR";
        String mapInfo;
        if (mapFiles == null || mapFiles.isEmpty()) {
            mapInfo = "[0/0] None";
        } else {
            String curMap = mapFiles.get(currentMapIndex);
            int tier = MapProgression.getDifficultyTier(curMap);
            mapInfo = String.format("[%d/%d] %s (Độ khó %d)%s",
                    currentMapIndex + 1, mapFiles.size(), curMap, tier, enemyTag);
        }
        int infoW = fm.stringWidth(mapInfo) + (int) Math.round(24 * k);
        int infoX = (int) Math.round((v.w - infoW) / 2.0);

        g.setColor(new Color(20, 18, 26, 210));
        g.fillRect(infoX, topY, infoW, barH);
        g.setColor((alive > 0) ? new Color(180, 110, 90) : new Color(105, 185, 145));
        g.setStroke(new BasicStroke((float) Math.max(1.5, 2.0 * k)));
        g.drawRect(infoX, topY, infoW, barH);

        g.setColor(new Color(240, 230, 200));
        int infoTextY = topY + (barH - fm.getHeight()) / 2 + fm.getAscent();
        g.drawString(mapInfo, infoX + (int) Math.round(12 * k), infoTextY);

        boolean canProceed = (alive == 0);
        String btnText = canProceed ? "NEXT MAP >" : "LOCKED (" + alive + ")";
        int btnW = Math.max((int) Math.round(144 * k), fm.stringWidth(btnText) + (int) Math.round(28 * k));
        int btnX = (int) Math.round(v.w) - pad - btnW;
        nextMapButton.setRect(btnX, topY, btnW, barH);

        Point2D mouse = getMouseInViewport(Input.mouse().getLocation());
        boolean hovered = (!hasActiveModal() && mouse != null && nextMapButton.contains(mouse));

        Color bg = !canProceed
                ? new Color(56, 30, 34, 220)
                : (hovered ? new Color(180, 115, 45, 240) : new Color(42, 36, 52, 230));
        Color border = !canProceed
                ? new Color(165, 75, 75)
                : (hovered ? new Color(255, 225, 130) : new Color(165, 145, 115));
        Color fg = !canProceed
                ? new Color(220, 150, 150)
                : (hovered ? Color.WHITE : new Color(240, 225, 195));

        g.setColor(bg);
        g.fillRect(btnX, topY, btnW, barH);
        g.setColor(border);
        g.drawRect(btnX, topY, btnW, barH);

        g.setColor(fg);
        int btnTextX = btnX + (btnW - fm.stringWidth(btnText)) / 2;
        int btnTextY = topY + (barH - fm.getHeight()) / 2 + fm.getAscent();
        g.drawString(btnText, btnTextX, btnTextY);
    }

    private void drawHud(Graphics2D g, Viewport v) {
        double k = v.k;
        int padX = (int) Math.round(14 * k);
        int hudBottomY = RoyalHudRenderer.render(g, v, player, uiFont);

        g.setFont(deriveUiFont(Font.BOLD, Math.max(11, 12 * k)));
        long dashCd = player.getDashCooldownRemainingMs();
        String dashText = (dashCd == 0) ? "OK" : (dashCd + "ms");
        String weaponText = "None";
        String skillText = "OK";
        int skillCost = 0;
        if (player.getCurrentWeapon() != null) {
            weaponText = player.getCurrentWeapon().getName();
            long skillCd = player.getCurrentWeapon().getSkillCooldownRemainingMs();
            skillText = (skillCd == 0) ? "OK" : (skillCd + "ms");
            skillCost = player.getCurrentWeapon().getSkillManaCost();
        }
        String skillLabel = (skillCost > 0) ? (skillText + ", " + skillCost + "MP") : skillText;
        String dmgBonusTag = (player.getBonusDamage() > 0) ? (" | +Dmg:" + player.getBonusDamage()) : "";
        String statusLine = player.getSkin().getDisplayName()
                + " | [" + (player.getCurrentWeaponIndex() + 1) + "/" + player.getWeaponArsenal().size() + "] "
                + weaponText + " (1/2,Q:Đổi VK)"
                + dmgBonusTag
                + " | J:Đánh | U:Skill(" + skillLabel + ")"
                + " | K:Dash(" + dashText + ")";

        int bottomH = (int) Math.round(26 * k);
        int bottomY = (int) Math.round(v.h) - bottomH - (int) Math.round(8 * k);
        g.setColor(new Color(18, 16, 22, 195));
        g.fillRect(padX, bottomY, (int) Math.round(v.w) - padX * 2, bottomH);
        g.setColor(new Color(235, 230, 215));
        g.drawString(statusLine, padX + (int) Math.round(10 * k), bottomY + (int) Math.round(17 * k));

        String notice = player.getActiveNotice();
        String screenNotice = getActiveScreenNotice();
        if (!notice.isEmpty()) {
            g.setFont(deriveUiFont(Font.BOLD, Math.max(12, 13 * k)));
            g.setColor(new Color(255, 225, 120));
            g.drawString(notice, padX, hudBottomY + (int) Math.round(18 * k));
        } else if (!screenNotice.isEmpty()) {
            g.setFont(deriveUiFont(Font.BOLD, Math.max(12, 14 * k)));
            g.setColor(new Color(255, 220, 110));
            g.drawString(screenNotice, padX, hudBottomY + (int) Math.round(18 * k));
        }

        int bossStackOffset = 0;
        for (Enemy boss : activeBosses) {
            if (boss instanceof PlayableBoss pb && !boss.isDead()) {
                pb.renderHealthBar(g, (int) Math.round(v.w), bottomY + (int) Math.round(10 * k) - bossStackOffset);
                bossStackOffset += 54;
            }
        }
    }

    private void drawChestStatDialog(Graphics2D g, Viewport v) {
        if (pendingChest == null || player == null) return;
        double k = v.k;
        int screenW = (int) Math.round(v.w);
        int screenH = (int) Math.round(v.h);

        g.setColor(new Color(0, 0, 0, 165));
        g.fillRect(0, 0, screenW, screenH);

        Font titleFont = deriveUiFont(Font.BOLD, Math.max(16, 20 * k));
        Font subFont = deriveUiFont(Font.PLAIN, Math.max(12, 14 * k));
        Font cardTitleFont = deriveUiFont(Font.BOLD, Math.max(13, 15 * k));
        Font cardSubFont = deriveUiFont(Font.PLAIN, Math.max(11, 12.5 * k));

        int boxW = (int) Math.round(560 * k);
        int boxH = (int) Math.round(310 * k);
        int boxX = (screenW - boxW) / 2;
        int boxY = (screenH - boxH) / 2;

        g.setColor(new Color(22, 18, 30, 245));
        g.fillRoundRect(boxX, boxY, boxW, boxH, (int) Math.round(14 * k), (int) Math.round(14 * k));
        g.setColor(new Color(235, 195, 95));
        g.setStroke(new BasicStroke((float) Math.max(2.0, 2.5 * k)));
        g.drawRoundRect(boxX, boxY, boxW, boxH, (int) Math.round(14 * k), (int) Math.round(14 * k));

        g.setFont(titleFont);
        FontMetrics titleFm = g.getFontMetrics();
        String title = "Rương kho báu! Chọn 1 chỉ số để tăng";
        g.setColor(new Color(255, 232, 145));
        g.drawString(title, boxX + (boxW - titleFm.stringWidth(title)) / 2, boxY + (int) Math.round(42 * k));

        g.setFont(subFont);
        FontMetrics subFm = g.getFontMetrics();
        String sub = "Bấm phím [1 - 4] hoặc click vào ô muốn nâng cấp";
        g.setColor(new Color(185, 210, 225));
        g.drawString(sub, boxX + (boxW - subFm.stringWidth(sub)) / 2, boxY + (int) Math.round(68 * k));

        String[] labels = {
            "[1] +1 HP tối đa",
            "[2] +1 Giáp tối đa",
            "[3] +30 Mana tối đa",
            "[4] +1 Sát thương"
        };
        String[] details = {
            "HP: " + player.getMaxHp() + " -> " + (player.getMaxHp() + 1) + " (Hồi 1 HP)",
            "Giáp: " + player.getMaxArmor() + " -> " + (player.getMaxArmor() + 1) + " (Hồi 1 Giáp)",
            "Mana: " + player.getMaxMana() + " -> " + (player.getMaxMana() + 30) + " (Hồi 30 MP)",
            "Bonus sát thương: +" + player.getBonusDamage() + " -> +" + (player.getBonusDamage() + 1)
        };
        Color[] accents = {
            new Color(220, 85, 95),
            new Color(135, 185, 225),
            new Color(85, 150, 245),
            new Color(245, 175, 70)
        };

        int cols = 2;
        int gapX = (int) Math.round(16 * k);
        int gapY = (int) Math.round(14 * k);
        int cardW = (boxW - (int) Math.round(56 * k) - gapX) / cols;
        int cardH = (int) Math.round(86 * k);
        int startX = boxX + (boxW - (cardW * 2 + gapX)) / 2;
        int startY = boxY + (int) Math.round(92 * k);

        Point2D mouse = getMouseInViewport(Input.mouse().getLocation());
        for (int i = 0; i < 4; i++) {
            int r = i / 2;
            int c = i % 2;
            int cx = startX + c * (cardW + gapX);
            int cy = startY + r * (cardH + gapY);
            chestStatButtons[i].setRect(cx, cy, cardW, cardH);

            boolean hovered = (mouse != null && chestStatButtons[i].contains(mouse));
            g.setColor(hovered ? new Color(56, 48, 72, 240) : new Color(34, 30, 46, 235));
            g.fillRoundRect(cx, cy, cardW, cardH, 10, 10);
            g.setColor(hovered ? Color.WHITE : accents[i]);
            g.setStroke(new BasicStroke(hovered ? 2.2f : 1.6f));
            g.drawRoundRect(cx, cy, cardW, cardH, 10, 10);

            g.setFont(cardTitleFont);
            FontMetrics ctfm = g.getFontMetrics();
            g.setColor(accents[i]);
            g.drawString(labels[i], cx + (cardW - ctfm.stringWidth(labels[i])) / 2, cy + (int) Math.round(33 * k));

            g.setFont(cardSubFont);
            FontMetrics csfm = g.getFontMetrics();
            g.setColor(new Color(230, 225, 215));
            g.drawString(details[i], cx + (cardW - csfm.stringWidth(details[i])) / 2, cy + (int) Math.round(60 * k));
        }
    }

    private void drawWeaponEvolutionDialog(Graphics2D g, Viewport v) {
        if (!pendingEvolution || player == null) return;
        double k = v.k;
        int screenW = (int) Math.round(v.w);
        int screenH = (int) Math.round(v.h);

        g.setColor(new Color(0, 0, 0, 170));
        g.fillRect(0, 0, screenW, screenH);

        Font titleFont = deriveUiFont(Font.BOLD, Math.max(16, 20 * k));
        Font subFont = deriveUiFont(Font.PLAIN, Math.max(12, 14 * k));
        Font cardTitleFont = deriveUiFont(Font.BOLD, Math.max(14, 16 * k));
        Font cardSubFont = deriveUiFont(Font.PLAIN, Math.max(11, 13 * k));

        int boxW = (int) Math.round(560 * k);
        int boxH = (int) Math.round(280 * k);
        int boxX = (screenW - boxW) / 2;
        int boxY = (screenH - boxH) / 2;

        g.setColor(new Color(22, 18, 32, 246));
        g.fillRoundRect(boxX, boxY, boxW, boxH, (int) Math.round(14 * k), (int) Math.round(14 * k));
        g.setColor(new Color(145, 225, 255));
        g.setStroke(new BasicStroke((float) Math.max(2.0, 2.5 * k)));
        g.drawRoundRect(boxX, boxY, boxW, boxH, (int) Math.round(14 * k), (int) Math.round(14 * k));

        g.setFont(titleFont);
        FontMetrics titleFm = g.getFontMetrics();
        String title = "Tiến hóa vũ khí! (Đã qua " + evolutionMilestoneCount + " map)";
        g.setColor(new Color(180, 240, 255));
        g.drawString(title, boxX + (boxW - titleFm.stringWidth(title)) / 2, boxY + (int) Math.round(44 * k));

        g.setFont(subFont);
        FontMetrics subFm = g.getFontMetrics();
        String sub = "Chọn vũ khí muốn tiến hóa (bấm phím [1] hoặc [2] hoặc click):";
        g.setColor(new Color(235, 225, 195));
        g.drawString(sub, boxX + (boxW - subFm.stringWidth(sub)) / 2, boxY + (int) Math.round(72 * k));

        List<Weapon> arsenal = player.getWeaponArsenal();
        int cardW = (int) Math.round(236 * k);
        int cardH = (int) Math.round(142 * k);
        int gapX = (int) Math.round(24 * k);
        int startX = boxX + (boxW - (cardW * 2 + gapX)) / 2;
        int startY = boxY + (int) Math.round(98 * k);

        Point2D mouse = getMouseInViewport(Input.mouse().getLocation());
        for (int i = 0; i < 2; i++) {
            int cx = startX + i * (cardW + gapX);
            int cy = startY;
            evolutionCardButtons[i].setRect(cx, cy, cardW, cardH);

            Weapon w = (i < arsenal.size()) ? arsenal.get(i) : null;
            boolean canEvo = (w != null && w.canEvolve());
            boolean hovered = (canEvo && mouse != null && evolutionCardButtons[i].contains(mouse));

            g.setColor(!canEvo
                    ? new Color(36, 32, 42, 210)
                    : (hovered ? new Color(50, 72, 95, 245) : new Color(32, 42, 60, 235)));
            g.fillRoundRect(cx, cy, cardW, cardH, 12, 12);
            g.setColor(!canEvo
                    ? new Color(110, 105, 115)
                    : (hovered ? Color.WHITE : new Color(120, 215, 250)));
            g.setStroke(new BasicStroke(hovered ? 2.4f : 1.7f));
            g.drawRoundRect(cx, cy, cardW, cardH, 12, 12);

            String header = (w != null) ? ("[" + (i + 1) + "] " + w.getName()) : ("[" + (i + 1) + "] Trống");
            String tierInfo = (w == null)
                    ? ""
                    : (canEvo ? ("Lv." + w.getLevel() + " -> Lv." + (w.getLevel() + 1)) : ("Lv." + w.getLevel() + " (TỐI ĐA)"));
            String statsInfo = (w == null)
                    ? ""
                    : ("Dmg: " + w.getDamage() + " | Skill: " + w.getSkillDamage());
            String actionInfo = canEvo ? ("Bấm [" + (i + 1) + "] để tiến hóa") : "Không thể nâng thêm";

            g.setFont(cardTitleFont);
            FontMetrics ctfm = g.getFontMetrics();
            g.setColor(canEvo ? new Color(255, 230, 150) : new Color(155, 150, 160));
            g.drawString(header, cx + (cardW - ctfm.stringWidth(header)) / 2, cy + (int) Math.round(34 * k));

            g.setFont(cardSubFont);
            FontMetrics csfm = g.getFontMetrics();
            g.setColor(canEvo ? new Color(150, 240, 190) : new Color(165, 155, 155));
            g.drawString(tierInfo, cx + (cardW - csfm.stringWidth(tierInfo)) / 2, cy + (int) Math.round(64 * k));

            g.setColor(new Color(220, 225, 235));
            g.drawString(statsInfo, cx + (cardW - csfm.stringWidth(statsInfo)) / 2, cy + (int) Math.round(90 * k));

            g.setColor(canEvo ? new Color(135, 220, 255) : new Color(145, 130, 130));
            g.drawString(actionInfo, cx + (cardW - csfm.stringWidth(actionInfo)) / 2, cy + (int) Math.round(120 * k));
        }
    }

    private void drawTransitionConfirmDialog(Graphics2D g, Viewport v) {
        if (pendingTransition == null) return;
        double k = v.k;
        int screenW = (int) Math.round(v.w);
        int screenH = (int) Math.round(v.h);

        g.setColor(new Color(0, 0, 0, 155));
        g.fillRect(0, 0, screenW, screenH);

        Font titleFont = deriveUiFont(Font.BOLD, Math.max(16, 19 * k));
        Font subFont = deriveUiFont(Font.PLAIN, Math.max(13, 14.5 * k));
        Font btnFont = deriveUiFont(Font.BOLD, Math.max(13, 15 * k));

        boolean isEnding = MapProgression.isEndingTarget(pendingTransition.targetMap());
        String question = isEnding
                ? "Bạn đã chinh phục Boss cuối! Tiến tới Ending?"
                : "Bạn có muốn qua map tiếp theo không?";
        String targetLabel = isEnding
                ? "Điểm đến: Cổng Ánh Sáng — Kết thúc hành trình"
                : ("Điểm đến: " + MapProgression.getDisplayName(pendingTransition.targetMap())
                        + " (" + pendingTransition.targetMap() + ")");

        FontMetrics titleFm = g.getFontMetrics(titleFont);
        FontMetrics subFm = g.getFontMetrics(subFont);
        int textMaxW = Math.max(titleFm.stringWidth(question), subFm.stringWidth(targetLabel));

        int boxW = Math.max((int) Math.round(460 * k), textMaxW + (int) Math.round(64 * k));
        int boxH = (int) Math.round(186 * k);
        int boxX = (screenW - boxW) / 2;
        int boxY = (screenH - boxH) / 2;

        g.setColor(new Color(22, 18, 30, 242));
        g.fillRoundRect(boxX, boxY, boxW, boxH, (int) Math.round(14 * k), (int) Math.round(14 * k));
        g.setColor(new Color(225, 185, 105));
        g.setStroke(new BasicStroke((float) Math.max(2.0, 2.5 * k)));
        g.drawRoundRect(boxX, boxY, boxW, boxH, (int) Math.round(14 * k), (int) Math.round(14 * k));

        g.setFont(titleFont);
        g.setColor(new Color(255, 240, 200));
        int qX = boxX + (boxW - titleFm.stringWidth(question)) / 2;
        int qY = boxY + (int) Math.round(48 * k);
        g.drawString(question, qX, qY);

        g.setFont(subFont);
        g.setColor(new Color(175, 215, 235));
        int tX = boxX + (boxW - subFm.stringWidth(targetLabel)) / 2;
        int tY = qY + (int) Math.round(32 * k);
        g.drawString(targetLabel, tX, tY);

        int btnW = (int) Math.round(164 * k);
        int btnH = (int) Math.round(42 * k);
        int gap = (int) Math.round(28 * k);
        int totalBtnsW = btnW * 2 + gap;
        int yesX = boxX + (boxW - totalBtnsW) / 2;
        int noX = yesX + btnW + gap;
        int btnY = boxY + boxH - btnH - (int) Math.round(24 * k);

        confirmYesButton.setRect(yesX, btnY, btnW, btnH);
        confirmNoButton.setRect(noX, btnY, btnW, btnH);

        Point2D mouse = getMouseInViewport(Input.mouse().getLocation());
        boolean yesHover = (mouse != null && confirmYesButton.contains(mouse));
        boolean noHover = (mouse != null && confirmNoButton.contains(mouse));

        drawConfirmButton(g, btnFont, confirmYesButton, "Có (Y / Enter)", yesHover,
                new Color(45, 130, 82, 235), new Color(70, 175, 110, 245), new Color(150, 240, 175));
        drawConfirmButton(g, btnFont, confirmNoButton, "Không (N / Esc)", noHover,
                new Color(125, 48, 52, 235), new Color(170, 68, 72, 245), new Color(240, 155, 155));
    }

    private void drawConfirmButton(
            Graphics2D g,
            Font font,
            Rectangle2D.Double rect,
            String label,
            boolean hovered,
            Color baseBg,
            Color hoverBg,
            Color borderColor
    ) {
        int x = (int) Math.round(rect.x);
        int y = (int) Math.round(rect.y);
        int w = (int) Math.round(rect.width);
        int h = (int) Math.round(rect.height);

        g.setColor(hovered ? hoverBg : baseBg);
        g.fillRoundRect(x, y, w, h, 8, 8);
        g.setColor(hovered ? Color.WHITE : borderColor);
        g.setStroke(new BasicStroke(hovered ? 2.2f : 1.6f));
        g.drawRoundRect(x, y, w, h, 8, 8);

        g.setFont(font);
        FontMetrics fm = g.getFontMetrics();
        g.setColor(Color.WHITE);
        int tx = x + (w - fm.stringWidth(label)) / 2;
        int ty = y + (h - fm.getHeight()) / 2 + fm.getAscent();
        g.drawString(label, tx, ty);
    }

    private void drawLoseOverlay(Graphics2D g, Viewport v) {
        double k = v.k;
        int screenW = (int) Math.round(v.w);
        int centerY = (int) Math.round(v.h * 0.44);

        g.setColor(new Color(0, 0, 0, 130));
        g.fillRect(0, 0, screenW, (int) Math.ceil(v.h));

        Font loseFont;
        try {
            loseFont = Resources.fonts().get("font/DungeonFont.ttf").deriveFont((float) (84 * k));
        } catch (Exception e) {
            loseFont = new Font("Monospaced", Font.BOLD, (int) Math.max(36, 72 * k));
        }

        g.setFont(loseFont);
        FontMetrics fm = g.getFontMetrics();
        String msg = "YOU DIED";
        int tx = (screenW - fm.stringWidth(msg)) / 2;
        int sh = Math.max(2, (int) Math.round(4 * k));

        g.setColor(new Color(20, 5, 5));
        g.drawString(msg, tx + sh, centerY + sh);
        g.setColor(new Color(235, 50, 50));
        g.drawString(msg, tx, centerY);

        g.setFont(new Font("Monospaced", Font.BOLD, (int) Math.max(12, 16 * k)));
        String subMsg = "An [R] de hoi sinh  |  An [ESC] de ve Menu";
        int subX = (screenW - g.getFontMetrics().stringWidth(subMsg)) / 2;
        g.setColor(new Color(230, 210, 170));
        g.drawString(subMsg, subX, centerY + (int) Math.round(45 * k));
    }
}