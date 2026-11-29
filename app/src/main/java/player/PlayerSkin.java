package player;

public enum PlayerSkin {
    KNIGHT_01("01", "Jade Knight", 6,  6, 5, 200, "Balanced"),
    KNIGHT_02("02", "Iron Knight", 11, 7, 6, 140, "Tank"),
    KNIGHT_03("03", "Frost Mage",  11, 4, 4, 280, "Mage"),
    KNIGHT_04("04", "Dark Knight", 11, 6, 4, 220, "Bruiser");

    private final String id;
    private final String displayName;
    private final int spawnFrames;
    private final int maxHp;
    private final int maxArmor;
    private final int maxMana;
    private final String roleLabel;

    PlayerSkin(String id, String displayName, int spawnFrames,
               int maxHp, int maxArmor, int maxMana, String roleLabel) {
        this.id = id;
        this.displayName = displayName;
        this.spawnFrames = spawnFrames;
        this.maxHp = maxHp;
        this.maxArmor = maxArmor;
        this.maxMana = maxMana;
        this.roleLabel = roleLabel;
    }

    public String getId() {
        return id;
    }

    public String getDisplayName() {
        return displayName;
    }

    public int getSpawnFrames() {
        return spawnFrames;
    }

    public int getMaxHp() {
        return maxHp;
    }

    public int getMaxArmor() {
        return maxArmor;
    }

    public int getMaxMana() {
        return maxMana;
    }

    public String getRoleLabel() {
        return roleLabel;
    }

    public PlayerSkin next() {
        PlayerSkin[] all = values();
        return all[(this.ordinal() + 1) % all.length];
    }
}