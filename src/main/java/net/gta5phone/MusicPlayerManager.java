package net.gta5phone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;
import net.minecraft.util.math.MathHelper;
import org.lwjgl.openal.AL10;
import org.lwjgl.stb.STBVorbis;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.libc.LibCStdlib;

import javax.imageio.ImageIO;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * Background music player backed by OpenAL (AL10) + LWJGL STBVorbis (.ogg)
 * and javax.sound.sampled (.wav). Zero external Gradle dependencies.
 * - Folder: config/gta5phone/music/
 * - Cover art: <trackname>.png or <trackname>.jpg next to the audio file
 * - Continues playing and auto-advancing even when the phone is closed
 * - Suppresses vanilla Minecraft background music while playing
 */
public final class MusicPlayerManager {
    public record Track(Path audioPath, String displayName, Path coverPath) {
    }

    private record DecodedAudio(ShortBuffer pcm, int channels, int sampleRate, boolean fromStb, boolean fromMemAlloc) {
    }

    private static final List<Track> TRACKS = new ArrayList<>();
    private static int currentIndex = 0;

    private static int alSource = 0;
    private static int alBuffer = 0;
    private static boolean playing = false;
    private static boolean paused = false;
    private static volatile boolean loading = false;
    private static volatile DecodedAudio pendingAudio = null;
    private static volatile String pendingError = null;
    private static volatile int loadGeneration = 0;

    private static float volume = 0.70f;
    private static String statusText = null;
    private static float statusTimer = 0.0f;
    private static long lastNanos = System.nanoTime();

    private static Identifier currentCoverId = null;
    private static NativeImageBackedTexture currentCoverTex = null;
    private static Path loadedCoverPath = null;

    private MusicPlayerManager() {
    }

    public static Path getMusicDir() {
        MinecraftClient client = MinecraftClient.getInstance();
        Path base = (client != null) ? client.runDirectory.toPath() : Path.of(".");
        Path dir = base.resolve("config").resolve("gta5phone").resolve("music");
        try {
            Files.createDirectories(dir);
        } catch (Exception ignored) {
        }
        return dir;
    }

    public static void openMusicFolder() {
        Path dir = getMusicDir();
        Util.getOperatingSystem().open(dir.toFile());
        setStatus("Открыта папка config/gta5phone/music/");
    }

    public static void init() {
        getMusicDir();
        scanTracks();
    }

    public static void scanTracks() {
        Path dir = getMusicDir();
        Path prevPath = (!TRACKS.isEmpty() && currentIndex < TRACKS.size())
                ? TRACKS.get(currentIndex).audioPath()
                : null;

        TRACKS.clear();
        try (Stream<Path> stream = Files.list(dir)) {
            stream.filter(Files::isRegularFile)
                    .filter(p -> {
                        String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
                        return n.endsWith(".ogg") || n.endsWith(".wav");
                    })
                    .sorted(Comparator.comparing(p -> p.getFileName().toString().toLowerCase(Locale.ROOT)))
                    .forEach(p -> {
                        String fileName = p.getFileName().toString();
                        int dot = fileName.lastIndexOf('.');
                        String baseName = (dot > 0) ? fileName.substring(0, dot) : fileName;
                        Path cover = findCover(dir, baseName);
                        TRACKS.add(new Track(p, baseName, cover));
                    });
        } catch (Exception ignored) {
        }

        if (TRACKS.isEmpty()) {
            currentIndex = 0;
            clearCoverTexture();
        } else if (prevPath != null) {
            int found = 0;
            for (int i = 0; i < TRACKS.size(); i++) {
                if (TRACKS.get(i).audioPath().equals(prevPath)) {
                    found = i;
                    break;
                }
            }
            currentIndex = found;
        } else {
            currentIndex = 0;
        }
    }

    private static Path findCover(Path dir, String baseName) {
        String[] exts = new String[]{".png", ".jpg", ".jpeg"};
        for (String ext : exts) {
            Path candidate = dir.resolve(baseName + ext);
            if (Files.isRegularFile(candidate)) {
                return candidate;
            }
        }
        return null;
    }

    public static void tick(MinecraftClient client) {
        long now = System.nanoTime();
        float dt = (now - lastNanos) / 1_000_000_000.0f;
        lastNanos = now;
        if (dt < 0.0f) dt = 0.0f;
        if (dt > 0.1f) dt = 0.1f;

        if (statusTimer > 0.0f) {
            statusTimer = Math.max(0.0f, statusTimer - dt);
            if (statusTimer <= 0.0f) {
                statusText = null;
            }
        }

        // Apply any decoded audio that finished loading on the worker thread
        DecodedAudio ready = pendingAudio;
        if (ready != null) {
            pendingAudio = null;
            loading = false;
            startDecodedAudio(ready);
        }

        String err = pendingError;
        if (err != null) {
            pendingError = null;
            loading = false;
            playing = false;
            paused = false;
            setStatus(err);
        }

        // Suppress vanilla Minecraft background music while our track is playing
        if (isActivelyPlaying() && client != null && client.getMusicTracker() != null) {
            client.getMusicTracker().stop();
        }

        // Auto-advance when the OpenAL source finishes playing the track
        if (playing && !paused && !loading && alSource != 0) {
            int state = AL10.alGetSourcei(alSource, AL10.AL_SOURCE_STATE);
            if (state == AL10.AL_STOPPED) {
                if (!TRACKS.isEmpty()) {
                    nextTrack();
                } else {
                    playing = false;
                }
            }
        }
    }

    public static void togglePlayPause() {
        if (TRACKS.isEmpty()) {
            scanTracks();
            if (TRACKS.isEmpty()) {
                setStatus("Нет треков (.ogg/.wav)");
                return;
            }
        }
        if (loading) {
            return;
        }
        if (!playing) {
            playTrackAt(currentIndex);
            return;
        }
        if (paused) {
            paused = false;
            if (alSource != 0) {
                AL10.alSourcef(alSource, AL10.AL_GAIN, volume);
                AL10.alSourcePlay(alSource);
            }
        } else {
            paused = true;
            if (alSource != 0) {
                AL10.alSourcePause(alSource);
            }
        }
    }

    public static void nextTrack() {
        if (TRACKS.isEmpty()) {
            scanTracks();
            if (TRACKS.isEmpty()) {
                setStatus("Нет треков (.ogg/.wav)");
                return;
            }
        }
        currentIndex = (currentIndex + 1) % TRACKS.size();
        playTrackAt(currentIndex);
    }

    public static void prevTrack() {
        if (TRACKS.isEmpty()) {
            scanTracks();
            if (TRACKS.isEmpty()) {
                setStatus("Нет треков (.ogg/.wav)");
                return;
            }
        }
        currentIndex = (currentIndex - 1 + TRACKS.size()) % TRACKS.size();
        playTrackAt(currentIndex);
    }

    public static void playTrackAt(int idx) {
        if (TRACKS.isEmpty()) {
            return;
        }
        currentIndex = Math.floorMod(idx, TRACKS.size());
        Track track = TRACKS.get(currentIndex);
        stopInternal();
        updateCoverTexture(track.coverPath());

        loading = true;
        playing = true;
        paused = false;
        setStatus("Загрузка...");
        final int gen = ++loadGeneration;
        final Path path = track.audioPath();

        Thread worker = new Thread(() -> {
            DecodedAudio decoded = null;
            try {
                String lower = path.getFileName().toString().toLowerCase(Locale.ROOT);
                if (lower.endsWith(".ogg")) {
                    decoded = decodeOgg(path);
                } else if (lower.endsWith(".wav")) {
                    decoded = decodeWav(path);
                }
            } catch (Throwable t) {
                if (gen == loadGeneration) {
                    pendingError = "Ошибка чтения трека";
                }
                return;
            }

            if (gen != loadGeneration) {
                freeDecoded(decoded);
                return;
            }
            if (decoded == null) {
                pendingError = "Формат не поддержан";
                return;
            }
            pendingAudio = decoded;
        }, "GTA5Phone-MusicDecoder");
        worker.setDaemon(true);
        worker.start();
    }

    private static DecodedAudio decodeOgg(Path path) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer channelsBuf = stack.mallocInt(1);
            IntBuffer sampleRateBuf = stack.mallocInt(1);
            ShortBuffer pcm = STBVorbis.stb_vorbis_decode_filename(
                    path.toAbsolutePath().toString(),
                    channelsBuf,
                    sampleRateBuf
            );
            if (pcm == null) {
                return null;
            }
            int ch = channelsBuf.get(0);
            int rate = sampleRateBuf.get(0);
            return new DecodedAudio(pcm, ch, rate, true, false);
        }
    }

    private static DecodedAudio decodeWav(Path path) throws Exception {
        File file = path.toFile();
        try (AudioInputStream raw = AudioSystem.getAudioInputStream(file)) {
            AudioFormat base = raw.getFormat();
            int ch = Math.max(1, Math.min(2, base.getChannels()));
            AudioFormat target = new AudioFormat(
                    AudioFormat.Encoding.PCM_SIGNED,
                    base.getSampleRate(),
                    16,
                    ch,
                    ch * 2,
                    base.getSampleRate(),
                    false
            );
            try (AudioInputStream pcmStream = AudioSystem.getAudioInputStream(target, raw)) {
                byte[] bytes = pcmStream.readAllBytes();
                ByteBuffer bb = MemoryUtil.memAlloc(bytes.length).order(ByteOrder.LITTLE_ENDIAN);
                bb.put(bytes).flip();
                ShortBuffer sb = bb.asShortBuffer();
                return new DecodedAudio(sb, ch, Math.round(target.getSampleRate()), false, true);
            }
        }
    }

    private static void startDecodedAudio(DecodedAudio decoded) {
        try {
            if (alSource == 0) {
                alSource = AL10.alGenSources();
            }
            if (alBuffer != 0) {
                AL10.alSourcei(alSource, AL10.AL_BUFFER, 0);
                AL10.alDeleteBuffers(alBuffer);
                alBuffer = 0;
            }

            int format = (decoded.channels() == 1) ? AL10.AL_FORMAT_MONO16 : AL10.AL_FORMAT_STEREO16;
            alBuffer = AL10.alGenBuffers();
            AL10.alBufferData(alBuffer, format, decoded.pcm(), decoded.sampleRate());
            AL10.alSourcei(alSource, AL10.AL_BUFFER, alBuffer);
            AL10.alSourcef(alSource, AL10.AL_GAIN, volume);
            AL10.alSourcePlay(alSource);

            playing = true;
            paused = false;
            statusText = null;
            statusTimer = 0.0f;

            MinecraftClient client = MinecraftClient.getInstance();
            if (client != null && client.getMusicTracker() != null) {
                client.getMusicTracker().stop();
            }
        } catch (Throwable t) {
            playing = false;
            paused = false;
            setStatus("Ошибка аудио OpenAL");
        } finally {
            freeDecoded(decoded);
        }
    }

    private static void freeDecoded(DecodedAudio decoded) {
        if (decoded == null || decoded.pcm() == null) {
            return;
        }
        try {
            if (decoded.fromStb()) {
                LibCStdlib.free(decoded.pcm());
            } else if (decoded.fromMemAlloc()) {
                MemoryUtil.memFree(decoded.pcm());
            }
        } catch (Throwable ignored) {
        }
    }

    private static void stopInternal() {
        loadGeneration++;
        DecodedAudio old = pendingAudio;
        pendingAudio = null;
        if (old != null) {
            freeDecoded(old);
        }
        loading = false;
        if (alSource != 0) {
            try {
                AL10.alSourceStop(alSource);
                AL10.alSourcei(alSource, AL10.AL_BUFFER, 0);
            } catch (Throwable ignored) {
            }
        }
        if (alBuffer != 0) {
            try {
                AL10.alDeleteBuffers(alBuffer);
            } catch (Throwable ignored) {
            }
            alBuffer = 0;
        }
    }

    public static void setVolume(float vol) {
        volume = MathHelper.clamp(vol, 0.0f, 1.0f);
        if (alSource != 0) {
            try {
                AL10.alSourcef(alSource, AL10.AL_GAIN, volume);
            } catch (Throwable ignored) {
            }
        }
    }

    public static float getVolume() {
        return volume;
    }

    public static boolean isPlaying() {
        return playing;
    }

    public static boolean isPaused() {
        return paused;
    }

    public static boolean isLoading() {
        return loading;
    }

    public static boolean isActivelyPlaying() {
        return playing && !paused;
    }

    public static Track getCurrentTrack() {
        if (TRACKS.isEmpty()) {
            return null;
        }
        return TRACKS.get(Math.floorMod(currentIndex, TRACKS.size()));
    }

    public static int getTrackCount() {
        return TRACKS.size();
    }

    public static int getCurrentIndex() {
        return currentIndex;
    }

    public static String getStatusText() {
        return statusText;
    }

    private static void setStatus(String text) {
        statusText = text;
        statusTimer = 2.6f;
    }

    public static Identifier getCurrentCoverId() {
        Track t = getCurrentTrack();
        Path target = (t != null) ? t.coverPath() : null;
        if (target == null) {
            if (loadedCoverPath != null) {
                clearCoverTexture();
            }
            return null;
        }
        if (!target.equals(loadedCoverPath)) {
            updateCoverTexture(target);
        }
        return currentCoverId;
    }

    private static void updateCoverTexture(Path coverPath) {
        if (coverPath == null) {
            clearCoverTexture();
            return;
        }
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.getTextureManager() == null) {
            return;
        }
        try {
            clearCoverTexture();
            String lower = coverPath.getFileName().toString().toLowerCase(Locale.ROOT);
            NativeImage image;
            if (lower.endsWith(".png")) {
                try (InputStream is = Files.newInputStream(coverPath)) {
                    image = NativeImage.read(is);
                }
            } else {
                BufferedImage bi = ImageIO.read(coverPath.toFile());
                if (bi == null) {
                    return;
                }
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                ImageIO.write(bi, "png", baos);
                image = NativeImage.read(new ByteArrayInputStream(baos.toByteArray()));
            }
            NativeImageBackedTexture tex = new NativeImageBackedTexture(image);
            Identifier id = Identifier.of(Gta5PhoneClient.MOD_ID, "music_cover_" + (System.nanoTime() & 0xFFFFF));
            client.getTextureManager().registerTexture(id, tex);
            currentCoverId = id;
            currentCoverTex = tex;
            loadedCoverPath = coverPath;
        } catch (Throwable ignored) {
            clearCoverTexture();
        }
    }

    private static void clearCoverTexture() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (currentCoverId != null && client != null && client.getTextureManager() != null) {
            try {
                client.getTextureManager().destroyTexture(currentCoverId);
            } catch (Throwable ignored) {
            }
        }
        if (currentCoverTex != null) {
            try {
                currentCoverTex.close();
            } catch (Throwable ignored) {
            }
        }
        currentCoverId = null;
        currentCoverTex = null;
        loadedCoverPath = null;
    }
}
