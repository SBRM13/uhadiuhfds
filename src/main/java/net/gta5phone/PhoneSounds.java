package net.gta5phone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Identifier;

public final class PhoneSounds {
    public static SoundEvent PHONE_OPEN;
    public static SoundEvent PHONE_CLOSE;
    public static SoundEvent PHONE_NAV;
    public static SoundEvent PHONE_SELECT;
    public static SoundEvent PHONE_BACK;

    private PhoneSounds() {
    }

    public static void register() {
        PHONE_OPEN = registerSound("phone_open");
        PHONE_CLOSE = registerSound("phone_close");
        PHONE_NAV = registerSound("phone_nav");
        PHONE_SELECT = registerSound("phone_select");
        PHONE_BACK = registerSound("phone_back");
    }

    private static SoundEvent registerSound(String name) {
        Identifier id = Identifier.of(Gta5PhoneClient.MOD_ID, name);
        return Registry.register(Registries.SOUND_EVENT, id, SoundEvent.of(id));
    }

    public static void play(SoundEvent sound, float pitch, float volume) {
        if (sound == null) {
            return;
        }
        MinecraftClient client = MinecraftClient.getInstance();
        if (client != null && client.getSoundManager() != null) {
            client.getSoundManager().play(PositionedSoundInstance.master(sound, pitch, volume));
        }
    }
}
