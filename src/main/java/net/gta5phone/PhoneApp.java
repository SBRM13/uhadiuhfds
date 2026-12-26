package net.gta5phone;

import net.minecraft.util.Identifier;

public enum PhoneApp {
    TELEGRAM(
            "Telegram",
            Identifier.of(Gta5PhoneClient.MOD_ID, "textures/gui/telegram_icon.png"),
            0xFF2AABEE
    ),
    RACES(
            "Гонки",
            Identifier.of(Gta5PhoneClient.MOD_ID, "textures/gui/races_icon.png"),
            0xFFFFB703
    ),
    MUSIC(
            "Музыка",
            Identifier.of(Gta5PhoneClient.MOD_ID, "textures/gui/music_icon.png"),
            0xFFA855F7
    ),
    SUMMON_CAR(
            "Машина",
            Identifier.of(Gta5PhoneClient.MOD_ID, "textures/gui/car_icon.png"),
            0xFF10B981
    );

    private final String title;
    private final Identifier icon;
    private final int accentColor;

    PhoneApp(String title, Identifier icon, int accentColor) {
        this.title = title;
        this.icon = icon;
        this.accentColor = accentColor;
    }

    public String getTitle() {
        return title;
    }

    public Identifier getIcon() {
        return icon;
    }

    public int getAccentColor() {
        return accentColor;
    }
}
