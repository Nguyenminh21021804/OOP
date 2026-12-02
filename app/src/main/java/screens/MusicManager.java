package screens;

import de.gurkenlabs.litiengine.Game;
import de.gurkenlabs.litiengine.gui.screens.Screen;
import de.gurkenlabs.litiengine.resources.Resources;
import de.gurkenlabs.litiengine.sound.Sound;

public final class MusicManager {
    private static final String MENU_MUSIC = "audio/bgm.wav";
    private static final String BATTLE_MUSIC = "audio/battle.wav";
    private static String currentTrack = "";
    private static boolean initialized = false;

    private MusicManager() {
    }

    public static void init() {
        if (initialized)
            return;
        initialized = true;

        Game.loop().attach(() -> {
            Screen current = Game.screens().current();
            if (current == null)
                return;

            if (current instanceof PlayScreen) {
                play(BATTLE_MUSIC);
            } else {
                play(MENU_MUSIC);
            }
        });

        play(MENU_MUSIC);
    }

    public static void play(String resourcePath) {
        if (resourcePath.equals(currentTrack)) {
            return;
        }
        Sound music = Resources.sounds().get(resourcePath);
        if (music != null) {
            Game.audio().playMusic(music);
            currentTrack = resourcePath;
        }
    }

    public static void setVolume(float volume) {
        Game.config().sound().setMusicVolume(Math.max(0f, Math.min(1f, volume)));
    }
}