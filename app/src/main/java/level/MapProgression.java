package level;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Định nghĩa thứ tự map và liên kết các cổng giữa Stage 1 & Stage 2:
 *  Stage 1: Map_01 -> Map_02_vuc_tham -> Map_03_trap -> Map_04_parkour -> Map_05_boss
 *           (Bí mật A: Map_01 <-> Map_01_challenge_room, Bí mật B: Map_04_parkour <-> Map_04_challenge_room)
 *  Stage 2: Stage2_Map_01 -> Stage2_Map_02 -> Stage2_Map_03 -> Stage2_Map_04 -> Stage2_Map_05_Boss
 *           (Bí mật A: Stage2_Map_01 <-> Stage2_Secret_A, Bí mật B: Stage2_Map_04 <-> Stage2_Secret_B)
 */
public final class MapProgression {

    public record Transition(String targetMap, String entrySide, String doorName) {
    }

    public static final String ENDING_TARGET = "__ENDING__";

    public static final String[] ORDERED_MAP_FILES = {
        "Map_01.tmx",
        "Map_02_vuc_tham.tmx",
        "Map_03_trap.tmx",
        "Map_04_parkour.tmx",
        "Map_05_boss.tmx",
        "Map_01_challenge_room.tmx",
        "Map_04_challenge_room.tmx",
        "Stage2_Map_01.tmx",
        "Stage2_Map_02.tmx",
        "Stage2_Map_03.tmx",
        "Stage2_Map_04.tmx",
        "Stage2_Map_05_Boss.tmx",
        "Stage2_Secret_A.tmx",
        "Stage2_Secret_B.tmx"
    };

    private static final Map<String, String> DISPLAY_NAMES = new LinkedHashMap<>();
    private static final Map<String, Integer> DIFFICULTY_TIERS = new LinkedHashMap<>();
    private static final Map<String, Map<String, Transition>> DOOR_LINKS = new LinkedHashMap<>();
    private static final Map<String, Transition> NEXT_MAIN_MAP = new LinkedHashMap<>();
    private static final Map<String, Transition> PREV_MAIN_MAP = new LinkedHashMap<>();

    static {
        // Tên hiển thị tương ứng theo bảng thiết kế Stage 1 & Stage 2
        DISPLAY_NAMES.put("Map_01.tmx", "Stage 1 - Phòng 1 (Chiến đấu)");
        DISPLAY_NAMES.put("Map_02_vuc_tham.tmx", "Stage 1 - Phòng 2 (Sảnh vào)");
        DISPLAY_NAMES.put("Map_03_trap.tmx", "Stage 1 - Phòng 3 (Lửa và gai)");
        DISPLAY_NAMES.put("Map_04_parkour.tmx", "Stage 1 - Phòng 4 (Vực thẳm)");
        DISPLAY_NAMES.put("Map_05_boss.tmx", "Stage 1 - Phòng 5 (Boss)");
        DISPLAY_NAMES.put("Map_01_challenge_room.tmx", "Stage 1 - Bí mật A");
        DISPLAY_NAMES.put("Map_04_challenge_room.tmx", "Stage 1 - Bí mật B");

        DISPLAY_NAMES.put("Stage2_Map_01.tmx", "Stage 2 - Phòng 1");
        DISPLAY_NAMES.put("Stage2_Map_02.tmx", "Stage 2 - Phòng 2");
        DISPLAY_NAMES.put("Stage2_Map_03.tmx", "Stage 2 - Phòng 3");
        DISPLAY_NAMES.put("Stage2_Map_04.tmx", "Stage 2 - Phòng 4");
        DISPLAY_NAMES.put("Stage2_Map_05_Boss.tmx", "Stage 2 - Phòng 5 (Boss)");
        DISPLAY_NAMES.put("Stage2_Secret_A.tmx", "Stage 2 - Bí mật A");
        DISPLAY_NAMES.put("Stage2_Secret_B.tmx", "Stage 2 - Bí mật B");
        DISPLAY_NAMES.put(ENDING_TARGET, "Kết thúc hành trình (Ending)");

        DIFFICULTY_TIERS.put("Map_01.tmx", 1);
        DIFFICULTY_TIERS.put("Map_02_vuc_tham.tmx", 2);
        DIFFICULTY_TIERS.put("Map_01_challenge_room.tmx", 2);
        DIFFICULTY_TIERS.put("Map_03_trap.tmx", 3);
        DIFFICULTY_TIERS.put("Map_04_parkour.tmx", 4);
        DIFFICULTY_TIERS.put("Map_04_challenge_room.tmx", 4);
        DIFFICULTY_TIERS.put("Map_05_boss.tmx", 5);

        DIFFICULTY_TIERS.put("Stage2_Map_01.tmx", 6);
        DIFFICULTY_TIERS.put("Stage2_Secret_A.tmx", 6);
        DIFFICULTY_TIERS.put("Stage2_Map_02.tmx", 7);
        DIFFICULTY_TIERS.put("Stage2_Map_03.tmx", 8);
        DIFFICULTY_TIERS.put("Stage2_Map_04.tmx", 9);
        DIFFICULTY_TIERS.put("Stage2_Secret_B.tmx", 9);
        DIFFICULTY_TIERS.put("Stage2_Map_05_Boss.tmx", 10);

        // --- Stage 1 ---
        link("Map_01.tmx", "door_east", "Map_02_vuc_tham.tmx", "west");
        link("Map_01.tmx", "door_north", "Map_01_challenge_room.tmx", "south");
        link("Map_01_challenge_room.tmx", "door_south", "Map_01.tmx", "north");

        link("Map_02_vuc_tham.tmx", "door_west", "Map_01.tmx", "east");
        link("Map_02_vuc_tham.tmx", "door_east", "Map_03_trap.tmx", "west");

        link("Map_03_trap.tmx", "door_west", "Map_02_vuc_tham.tmx", "east");
        link("Map_03_trap.tmx", "door_east", "Map_04_parkour.tmx", "west");

        link("Map_04_parkour.tmx", "door_west", "Map_03_trap.tmx", "east");
        link("Map_04_parkour.tmx", "door_north", "Map_04_challenge_room.tmx", "south");
        link("Map_04_parkour.tmx", "door_east", "Map_05_boss.tmx", "west");
        link("Map_04_challenge_room.tmx", "door_south", "Map_04_parkour.tmx", "north");

        link("Map_05_boss.tmx", "door_west", "Map_04_parkour.tmx", "east");
        link("Map_05_boss.tmx", "door_east", "Stage2_Map_01.tmx", "west");

        // --- Stage 2 ---
        link("Stage2_Map_01.tmx", "door_west", "Map_05_boss.tmx", "east");
        link("Stage2_Map_01.tmx", "door_north", "Stage2_Secret_A.tmx", "south");
        link("Stage2_Map_01.tmx", "door_east", "Stage2_Map_02.tmx", "west");
        link("Stage2_Secret_A.tmx", "door_south", "Stage2_Map_01.tmx", "north");

        link("Stage2_Map_02.tmx", "door_west", "Stage2_Map_01.tmx", "east");
        link("Stage2_Map_02.tmx", "door_east", "Stage2_Map_03.tmx", "west");

        link("Stage2_Map_03.tmx", "door_west", "Stage2_Map_02.tmx", "east");
        link("Stage2_Map_03.tmx", "door_east", "Stage2_Map_04.tmx", "west");

        link("Stage2_Map_04.tmx", "door_west", "Stage2_Map_03.tmx", "east");
        link("Stage2_Map_04.tmx", "door_north", "Stage2_Secret_B.tmx", "south");
        link("Stage2_Map_04.tmx", "door_east", "Stage2_Map_05_Boss.tmx", "west");
        link("Stage2_Secret_B.tmx", "door_south", "Stage2_Map_04.tmx", "north");

        link("Stage2_Map_05_Boss.tmx", "door_west", "Stage2_Map_04.tmx", "east");
        link("Stage2_Map_05_Boss.tmx", "door_east", ENDING_TARGET, "ending");

        // Luồng tiến / lùi tuyến tính cho nút NEXT MAP > và phím mũi tên
        List<String> mainChain = List.of(
            "Map_01.tmx",
            "Map_02_vuc_tham.tmx",
            "Map_03_trap.tmx",
            "Map_04_parkour.tmx",
            "Map_05_boss.tmx",
            "Stage2_Map_01.tmx",
            "Stage2_Map_02.tmx",
            "Stage2_Map_03.tmx",
            "Stage2_Map_04.tmx",
            "Stage2_Map_05_Boss.tmx"
        );
        for (int i = 0; i < mainChain.size(); i++) {
            String cur = mainChain.get(i);
            if (i + 1 < mainChain.size()) {
                NEXT_MAIN_MAP.put(cur, new Transition(mainChain.get(i + 1), "west", "door_east"));
            } else {
                NEXT_MAIN_MAP.put(cur, new Transition(ENDING_TARGET, "ending", "door_east"));
            }
            if (i > 0) {
                PREV_MAIN_MAP.put(cur, new Transition(mainChain.get(i - 1), "east", "door_west"));
            }
        }
        // Ở phòng bí mật: tiến/lùi đều dẫn về phòng chính chứa nó
        NEXT_MAIN_MAP.put("Map_01_challenge_room.tmx", new Transition("Map_01.tmx", "north", "door_south"));
        PREV_MAIN_MAP.put("Map_01_challenge_room.tmx", new Transition("Map_01.tmx", "north", "door_south"));
        NEXT_MAIN_MAP.put("Map_04_challenge_room.tmx", new Transition("Map_04_parkour.tmx", "north", "door_south"));
        PREV_MAIN_MAP.put("Map_04_challenge_room.tmx", new Transition("Map_04_parkour.tmx", "north", "door_south"));
        NEXT_MAIN_MAP.put("Stage2_Secret_A.tmx", new Transition("Stage2_Map_01.tmx", "north", "door_south"));
        PREV_MAIN_MAP.put("Stage2_Secret_A.tmx", new Transition("Stage2_Map_01.tmx", "north", "door_south"));
        NEXT_MAIN_MAP.put("Stage2_Secret_B.tmx", new Transition("Stage2_Map_04.tmx", "north", "door_south"));
        PREV_MAIN_MAP.put("Stage2_Secret_B.tmx", new Transition("Stage2_Map_04.tmx", "north", "door_south"));
    }

    private MapProgression() {
    }

    private static void link(String fromMap, String doorName, String toMap, String entrySide) {
        DOOR_LINKS.computeIfAbsent(fromMap, k -> new LinkedHashMap<>())
                .put(doorName, new Transition(toMap, entrySide, doorName));
    }

    public static Transition getDoorTransition(String currentMap, String doorName) {
        if (currentMap == null || doorName == null) {
            return null;
        }
        Map<String, Transition> doors = DOOR_LINKS.get(currentMap);
        return (doors != null) ? doors.get(doorName) : null;
    }

    public static Map<String, Transition> getDoorsFor(String currentMap) {
        Map<String, Transition> doors = DOOR_LINKS.get(currentMap);
        return (doors != null) ? doors : Map.of();
    }

    public static Transition getNextTransition(String currentMap) {
        return NEXT_MAIN_MAP.get(currentMap);
    }

    public static Transition getPrevTransition(String currentMap) {
        return PREV_MAIN_MAP.get(currentMap);
    }

    public static boolean isEndingTarget(String mapFile) {
        return ENDING_TARGET.equals(mapFile);
    }

    public static String getDisplayName(String mapFile) {
        if (mapFile == null) {
            return "";
        }
        return DISPLAY_NAMES.getOrDefault(mapFile, mapFile);
    }

    public static int getDifficultyTier(String mapFile) {
        if (mapFile == null) {
            return 1;
        }
        String clean = mapFile.startsWith("maps/") ? mapFile.substring(5) : mapFile;
        return DIFFICULTY_TIERS.getOrDefault(clean, 1);
    }

    public static double getEnemyHpMultiplier(int tier) {
        return 1.0 + Math.max(0, tier - 1) * 0.22;
    }

    public static int getEnemyBonusDamage(int tier) {
        return Math.max(0, tier - 1) / 3;
    }

    public static double getEnemySpeedMultiplier(int tier) {
        return Math.min(1.38, 1.0 + Math.max(0, tier - 1) * 0.04);
    }

    public static double getEnemyCooldownScale(int tier) {
        return Math.max(0.72, 1.0 - Math.max(0, tier - 1) * 0.03);
    }
}
