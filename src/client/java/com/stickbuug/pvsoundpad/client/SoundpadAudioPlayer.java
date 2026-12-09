package com.stickbuug.pvsoundpad.client;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.SourceDataLine;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.util.Locale;

public class SoundpadAudioPlayer {

    private short[] currentSamples = null;
    private int cursor = 0;
    private final java.util.Set<String> loopTracks = new java.util.HashSet<>();
    public synchronized boolean isLooping(String name) { return loopTracks.contains(name); }
    public synchronized void toggleLoop(String name) { if (!loopTracks.remove(name)) loopTracks.add(name); }
    public synchronized void setLoopTracks(java.util.Collection<String> names) { loopTracks.clear(); loopTracks.addAll(names); }
    public synchronized java.util.Set<String> getLoopTracks() { return new java.util.HashSet<>(loopTracks); }
    private boolean paused = false;
    private boolean manuallyStarted;
    private String activeTrackName = "";
    private String lastError = "";

    private long lastMicCaptureTimeMs = 0L;

    private boolean outputToMic = true;
    private boolean outputToHeadphones = true;

    private double gainDb = 0.0;
    private float linearGain = 1.0f;

    private static final AudioFormat TARGET_FORMAT = new AudioFormat(
            AudioFormat.Encoding.PCM_SIGNED,
            48000f,
            16,
            1,
            2,
            48000f,
            false
    );

    private static final AudioFormat SPEAKER_FORMAT = new AudioFormat(48000f, 16, 2, true, false);
    private final java.util.ArrayDeque<short[]> monitorFrames = new java.util.ArrayDeque<>();
    private long alDevice, alContext;
    private int alSource;
    private final java.util.ArrayDeque<Integer> alBuffers = new java.util.ArrayDeque<>();
    private SourceDataLine speakerLine = null;
    private volatile int outputDeviceIndex = 0;
    private volatile boolean outputDeviceChanged = false;
    private volatile String outputError = "";

    public java.util.List<javax.sound.sampled.Mixer.Info> getOutputDevices() {
        java.util.List<javax.sound.sampled.Mixer.Info> result = new java.util.ArrayList<>();
        DataLine.Info line = new DataLine.Info(SourceDataLine.class, SPEAKER_FORMAT);
        for (javax.sound.sampled.Mixer.Info info : AudioSystem.getMixerInfo())
            if (AudioSystem.getMixer(info).isLineSupported(line)) result.add(info);
        return result;
    }
    public String getOutputDeviceName() {
        var devices = getOutputDevices();
        return outputDeviceIndex == 0 || outputDeviceIndex > devices.size() ? "System default" : devices.get(outputDeviceIndex - 1).getName();
    }
    public void nextOutputDevice() {
        outputDeviceIndex = (outputDeviceIndex + 1) % (getOutputDevices().size() + 1);
        outputDeviceChanged = true;
        outputError = "";
    }
    public String getOutputError() { return outputError; }

    private volatile boolean speakerRunning = false;

    public SoundpadAudioPlayer() {
        startSpeakerThread();
    }

    // ===================== PUBLIC =====================

    public synchronized boolean playFile(File audioFile) { return playFile(audioFile, true); }
    public synchronized boolean playFile(File audioFile, boolean manual) {
        lastError = "";
        if (audioFile == null || !audioFile.isFile()) {
            lastError = "File not found";
            return false;
        }

        short[] loaded = decodeToPcm(audioFile);
        if (loaded == null || loaded.length == 0) {
            if (lastError.isEmpty()) {
                lastError = "Cannot decode audio";
            }
            return false;
        }

        monitorFrames.clear();
        this.manuallyStarted = manual;
        this.currentSamples = loaded;
        this.cursor = 0;
        this.paused = false;
        this.activeTrackName = audioFile.getName();
        return true;
    }

    public boolean convertToWav(File source, File destination) {
        short[] samples = decodeToPcm(source);
        if (samples == null || samples.length == 0) return false;
        byte[] bytes = new byte[samples.length * 2];
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(samples);
        java.nio.file.Path temp = null;
        try {
            temp = Files.createTempFile(destination.toPath().getParent(), "soundpad-", ".tmp");
            try (var out = Files.newOutputStream(temp)) {
                ByteBuffer header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
                header.put(new byte[]{'R','I','F','F'}).putInt(36 + bytes.length);
                header.put(new byte[]{'W','A','V','E','f','m','t',' '}).putInt(16);
                header.putShort((short)1).putShort((short)1).putInt(48000).putInt(96000);
                header.putShort((short)2).putShort((short)16);
                header.put(new byte[]{'d','a','t','a'}).putInt(bytes.length);
                out.write(header.array()); out.write(bytes);
            }
            Files.move(temp, destination.toPath());
            return true;
        } catch (Exception e) {
            lastError = "Conversion failed: " + e.getMessage();
            if (temp != null) try { Files.deleteIfExists(temp); } catch (Exception ignored) { }
            return false;
        }
    }

    public synchronized void stop() {
        monitorFrames.clear();
        this.currentSamples = null;
        this.cursor = 0;
        this.paused = false;
        this.activeTrackName = "";
    }

    public synchronized void togglePause() {
        if (currentSamples != null && cursor < currentSamples.length) {
            this.paused = !this.paused;
        }
    }

    public synchronized boolean isPlaying() {
        return currentSamples != null && cursor < currentSamples.length;
    }

    public synchronized boolean isManuallyStarted() { return manuallyStarted; }

    public synchronized boolean isPaused() {
        return paused;
    }

    public synchronized String getActiveTrackName() {
        return activeTrackName;
    }

    public synchronized String getLastError() {
        return lastError;
    }

    public synchronized float getProgress() {
        if (currentSamples == null || currentSamples.length == 0) return 0f;
        return Math.min(1f, Math.max(0f, (float) cursor / currentSamples.length));
    }

    public synchronized int getPositionSeconds() { return cursor / 48000; }

    public synchronized int getDurationSeconds() { return currentSamples == null ? 0 : currentSamples.length / 48000; }

    public synchronized void seekTo(float progress) {
        if (currentSamples != null) { monitorFrames.clear(); cursor = (int) (Math.max(0f, Math.min(0.99999f, progress)) * currentSamples.length); }
    }

    public synchronized void seekSeconds(int delta) {
        if (currentSamples != null) { monitorFrames.clear(); cursor = (int) Math.max(0, Math.min(currentSamples.length - 1L, cursor + delta * 48000L)); }
    }

    public synchronized boolean isOutputToMic() {
        return outputToMic;
    }

    public synchronized void setOutputToMic(boolean value) {
        this.outputToMic = value;
    }

    public synchronized boolean isOutputToHeadphones() {
        return outputToHeadphones;
    }

    public synchronized void setOutputToHeadphones(boolean value) {
        this.outputToHeadphones = value;
        if (!value) monitorFrames.clear();
    }

    public synchronized double getGainDb() {
        return gainDb;
    }

    public synchronized void setGainDb(double db) {
        double clamped = Math.max(-40.0, Math.min(12.0, db));
        this.gainDb = clamped;
        this.linearGain = clamped <= -40.0 ? 0.0f : (float) Math.pow(10.0, clamped / 20.0);
    }

    public synchronized short[] readMicFrame(int frameSize) {
        lastMicCaptureTimeMs = System.currentTimeMillis();
        if (!outputToMic || !isPlaying() || paused) {
            return new short[frameSize];
        }
        short[] frame = readNextFrameInternal(frameSize, true);
        if (outputToHeadphones) {
            if (monitorFrames.size() >= 10) monitorFrames.removeFirst();
            monitorFrames.addLast(frame);
        }
        return frame;
    }

    // ===================== DECODING =====================

    private short[] decodeToPcm(File file) {
        String name = file.getName().toLowerCase(Locale.ROOT);



        if (name.endsWith(".mp3")) {
            try { return decodeMp3(file); }
            catch (Exception e) { lastError = "MP3: " + e.getMessage(); return null; }
        }
        // 1. Пробуем стандартный способ
        try {
            short[] result = decodeWithAudioSystem(file);
            if (result != null && result.length > 0) {
                return result;
            }
        } catch (Exception ignored) {
        }

        if (!name.endsWith(".wav")) { lastError = "Unsupported or damaged audio: " + file.getName(); return null; }

        // 2. Ручной парсер RIFF/PCM
        try {
            return decodeWavManually(file);
        } catch (Exception e) {
            e.printStackTrace();
            lastError = "Cannot read WAV: " + e.getMessage();
            return null;
        }
    }

    private short[] decodeMp3(File file) throws Exception {
        try (var input = new java.io.BufferedInputStream(Files.newInputStream(file.toPath()))) {
            var bitstream = new javazoom.jl.decoder.Bitstream(input);
            var decoder = new javazoom.jl.decoder.Decoder();
            var output = new java.io.ByteArrayOutputStream();
            int sampleRate = 0;
            javazoom.jl.decoder.Header header;
            while ((header = bitstream.readFrame()) != null) {
                var frame = (javazoom.jl.decoder.SampleBuffer) decoder.decodeFrame(header, bitstream);
                int channels = frame.getChannelCount(); sampleRate = frame.getSampleFrequency();
                short[] pcm = frame.getBuffer();
                for (int i = 0; i + channels <= frame.getBufferLength(); i += channels) {
                    int sum = 0; for (int c = 0; c < channels; c++) sum += pcm[i+c];
                    int value = sum / channels; output.write(value & 255); output.write((value >>> 8) & 255);
                }
                bitstream.closeFrame();
            }
            bitstream.close();
            byte[] raw = output.toByteArray(); short[] mono = new short[raw.length/2];
            ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(mono);
            return mono.length == 0 ? mono : resample(mono, sampleRate, 48000);
        }
    }

    private short[] decodeWithAudioSystem(File file) throws Exception {
        try (AudioInputStream original = file.getName().toLowerCase(Locale.ROOT).endsWith(".ogg")
                ? new javazoom.spi.vorbis.sampled.file.VorbisAudioFileReader().getAudioInputStream(file)
                : AudioSystem.getAudioInputStream(file)) {
            AudioFormat src = original.getFormat();

            float sampleRate = src.getSampleRate() > 0 ? src.getSampleRate() : 44100f;
            int channels = src.getChannels() > 0 ? src.getChannels() : 1;

            AudioFormat pcm16 = new AudioFormat(
                    AudioFormat.Encoding.PCM_SIGNED,
                    sampleRate,
                    16,
                    channels,
                    channels * 2,
                    sampleRate,
                    false
            );

            try (AudioInputStream pcmStream = file.getName().toLowerCase(Locale.ROOT).endsWith(".ogg")
                    ? new javazoom.spi.vorbis.sampled.convert.VorbisFormatConversionProvider().getAudioInputStream(pcm16, original)
                    : AudioSystem.getAudioInputStream(pcm16, original)) {
                byte[] raw = pcmStream.readAllBytes();
                ByteBuffer data = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
                int frames = raw.length / (channels * 2);
                short[] mono = new short[frames];
                for (int i = 0; i < frames; i++) {
                    long sum = 0;
                    for (int ch = 0; ch < channels; ch++) sum += data.getShort();
                    mono[i] = (short) (sum / channels);
                }
                return frames == 0 ? mono : resample(mono, Math.round(sampleRate), 48000);
            }
        }
    }

    private short[] decodeWavManually(File file) throws Exception {
        byte[] data = Files.readAllBytes(file.toPath());
        ByteBuffer bb = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);

        if (bb.getInt() != 0x46464952) throw new Exception("Not a RIFF file"); // RIFF
        bb.getInt(); // size
        if (bb.getInt() != 0x45564157) throw new Exception("Not a WAVE file"); // WAVE

        int channels = 1;
        int sampleRate = 44100;
        int bitsPerSample = 16;
        int dataOffset = -1;
        int dataSize = 0;

        while (bb.remaining() > 8) {
            int chunkId = bb.getInt();
            int chunkSize = bb.getInt();

            if (chunkId == 0x20746d66) { // "fmt "
                int audioFormat = bb.getShort() & 0xFFFF;
                channels = bb.getShort() & 0xFFFF;
                sampleRate = bb.getInt();
                bb.getInt(); // byteRate
                bb.getShort(); // blockAlign
                bitsPerSample = bb.getShort() & 0xFFFF;

                int remaining = chunkSize - 16;
                if (remaining > 0) {
                    bb.position(bb.position() + remaining);
                }

                if (audioFormat != 1) {
                    throw new Exception("Only PCM WAV supported (format=" + audioFormat + ")");
                }
                if (bitsPerSample != 8 && bitsPerSample != 16) {
                    throw new Exception("Only 8/16-bit PCM supported");
                }
            } else if (chunkId == 0x61746164) { // "data"
                dataOffset = bb.position();
                dataSize = chunkSize;
                break;
            } else {
                bb.position(bb.position() + chunkSize);
            }
        }

        if (dataOffset < 0) {
            throw new Exception("No data chunk found");
        }

        ByteBuffer dataBuf = ByteBuffer.wrap(data, dataOffset, dataSize).order(ByteOrder.LITTLE_ENDIAN);
        int bytesPerSample = bitsPerSample / 8;
        int sampleCount = dataSize / bytesPerSample / channels;

        short[] mono = new short[sampleCount];

        for (int i = 0; i < sampleCount; i++) {
            int sum = 0;
            for (int ch = 0; ch < channels; ch++) {
                int s;
                if (bitsPerSample == 16) {
                    s = dataBuf.getShort();
                } else {
                    s = ((dataBuf.get() & 0xFF) - 128) << 8;
                }
                sum += s;
            }
            mono[i] = (short) (sum / channels);
        }

        if (sampleRate == 48000) {
            return mono;
        }
        return resample(mono, sampleRate, 48000);
    }

    private short[] resample(short[] input, int fromRate, int toRate) {
        if (fromRate == toRate) return input;

        double ratio = (double) toRate / fromRate;
        int newLength = (int) (input.length * ratio);
        short[] output = new short[newLength];

        for (int i = 0; i < newLength; i++) {
            double srcPos = i / ratio;
            int idx = (int) srcPos;
            double frac = srcPos - idx;

            short s1 = input[Math.min(idx, input.length - 1)];
            short s2 = input[Math.min(idx + 1, input.length - 1)];
            output[i] = (short) (s1 + (s2 - s1) * frac);
        }
        return output;
    }

    // ===================== FRAME READING =====================

    private short[] readNextFrameInternal(int frameSize, boolean advanceCursor) {
        short[] frame = new short[frameSize];
        if (!isPlaying() || paused) return frame;

        int remaining = currentSamples.length - cursor;
        int toCopy = Math.min(frameSize, remaining);

        for (int i = 0; i < toCopy; i++) {
            float sample = currentSamples[cursor + i] * linearGain;
            if (sample > Short.MAX_VALUE) sample = Short.MAX_VALUE;
            if (sample < Short.MIN_VALUE) sample = Short.MIN_VALUE;
            frame[i] = (short) sample;
        }

        if (advanceCursor) {
            cursor += toCopy;
            if (cursor >= currentSamples.length) {
                if (loopTracks.contains(activeTrackName)) cursor = 0;
                else { currentSamples = null; cursor = 0; paused = false; activeTrackName = ""; }
            }
        }
        return frame;
    }

    // ===================== SPEAKER =====================

    private void startSpeakerThread() {
        if (speakerRunning) return;
        speakerRunning = true;

        Thread t = new Thread(() -> {
            final int frameSize = 960;
            byte[] byteBuf = new byte[frameSize * 2];

            while (speakerRunning) {
                if (outputDeviceChanged) { closeSpeakerLine(); outputDeviceChanged = false; }
                short[] samples = null;
                boolean write = false;

                synchronized (this) {
                    if (!monitorFrames.isEmpty() && outputToHeadphones && !paused) {
                        samples = monitorFrames.removeFirst();
                        write = true;
                    } else if (isPlaying() && !paused) {
                        long now = System.currentTimeMillis();
                        boolean micDriving = outputToMic && (now - lastMicCaptureTimeMs < 80L);

                        if (outputToHeadphones && !micDriving) {
                            samples = readNextFrameInternal(frameSize, true);
                            write = true;
                        } else if (!outputToMic) {
                            readNextFrameInternal(frameSize, true);
                        }
                    }
                }

                if (write && samples != null) {
                    ensureSpeakerLine();
                    if (alContext != 0) {
                        while (org.lwjgl.openal.AL10.alGetSourcei(alSource, org.lwjgl.openal.AL10.AL_BUFFERS_PROCESSED) > 0) {
                            int done = org.lwjgl.openal.AL10.alSourceUnqueueBuffers(alSource);
                            org.lwjgl.openal.AL10.alDeleteBuffers(done);
                            alBuffers.remove(done);
                        }
                        while (alBuffers.size() >= 6) {
                            try { Thread.sleep(5); } catch (InterruptedException e) { Thread.currentThread().interrupt(); break; }
                            if (org.lwjgl.openal.AL10.alGetSourcei(alSource, org.lwjgl.openal.AL10.AL_BUFFERS_PROCESSED) > 0) {
                                int done = org.lwjgl.openal.AL10.alSourceUnqueueBuffers(alSource);
                                org.lwjgl.openal.AL10.alDeleteBuffers(done); alBuffers.remove(done);
                            }
                        }
                        java.nio.ShortBuffer pcm = org.lwjgl.BufferUtils.createShortBuffer(samples.length);
                        pcm.put(samples).flip();
                        int buffer = org.lwjgl.openal.AL10.alGenBuffers();
                        org.lwjgl.openal.AL10.alBufferData(buffer, org.lwjgl.openal.AL10.AL_FORMAT_MONO16, pcm, 48000);
                        org.lwjgl.openal.AL10.alSourceQueueBuffers(alSource, buffer); alBuffers.add(buffer);
                        if (org.lwjgl.openal.AL10.alGetSourcei(alSource, org.lwjgl.openal.AL10.AL_SOURCE_STATE) != org.lwjgl.openal.AL10.AL_PLAYING)
                            org.lwjgl.openal.AL10.alSourcePlay(alSource);
                    } else {
                        try { Thread.sleep(20); } catch (InterruptedException e) { Thread.currentThread().interrupt(); break; }
                    }
                } else {
                    try {
                        Thread.sleep(15);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            }
            closeSpeakerLine();
        }, "Soundpad-Speaker");

        t.setDaemon(true);
        t.start();
    }

    private void ensureSpeakerLine() {
        if (alContext != 0) return;
        try {
            alDevice = org.lwjgl.openal.ALC10.alcOpenDevice((java.nio.ByteBuffer) null);
            if (alDevice == 0) throw new IllegalStateException("OpenAL device unavailable");
            var caps = org.lwjgl.openal.ALC.createCapabilities(alDevice);
            alContext = org.lwjgl.openal.ALC10.alcCreateContext(alDevice, (java.nio.IntBuffer) null);
            if (alContext == 0 || !caps.ALC_EXT_thread_local_context || !org.lwjgl.openal.EXTThreadLocalContext.alcSetThreadContext(alContext)) throw new IllegalStateException("OpenAL thread context unavailable");
            org.lwjgl.openal.AL.createCapabilities(caps);
            alSource = org.lwjgl.openal.AL10.alGenSources();
            outputError = "";
        } catch (Exception e) {
            outputError = "Headphones unavailable: " + e.getMessage();
            closeSpeakerLine();
        }
    }

    private void closeSpeakerLine() {
        if (alContext != 0) {
            if (alSource != 0) {
                org.lwjgl.openal.AL10.alSourceStop(alSource);
                org.lwjgl.openal.AL10.alDeleteSources(alSource);
                for (int buffer : alBuffers) org.lwjgl.openal.AL10.alDeleteBuffers(buffer);
                alBuffers.clear(); alSource = 0;
            }
            org.lwjgl.openal.EXTThreadLocalContext.alcSetThreadContext(0);
            org.lwjgl.openal.ALC10.alcDestroyContext(alContext); alContext = 0;
        }
        if (alDevice != 0) { org.lwjgl.openal.ALC10.alcCloseDevice(alDevice); alDevice = 0; }
    }
}
