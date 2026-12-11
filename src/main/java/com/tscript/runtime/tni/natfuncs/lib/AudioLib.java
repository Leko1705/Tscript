package com.tscript.runtime.tni.natfuncs.lib;

import com.tscript.runtime.core.TscriptVM;
import com.tscript.runtime.tni.Environment;
import com.tscript.runtime.typing.*;

import javax.sound.sampled.*;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.*;

import static com.tscript.runtime.tni.natfuncs.lib.LibFunction.*;

/**
 * The builtin namespace {@code audio} of the reference implementation with the class
 * {@code Sound}: sound samples given as channels of numbers in [-1, 1] (or as a data URI
 * of a WAV, AIFF or AU file) that can be played asynchronously and in a loop. All sounds
 * stop at the end of the program.
 */
public final class AudioLib {

    private AudioLib() {
    }

    public static final Type SOUND = Type.newBuilder("audio.Sound")
            .setConstructor(AudioLib::newSound)
            .build();

    public static Type create() {
        return Type.newBuilder("audio").setAbstract(true)
                .addMember(Member.of(Visibility.PUBLIC, false, "Sound", SOUND))
                .build();
    }

    private static final Map<TscriptVM, List<Clip>> clips = Collections.synchronizedMap(new WeakHashMap<>());
    private static boolean warned = false;

    private static TObject newSound(Environment env, List<TObject> args) {
        TObject buffers = args.get(0);
        try {
            if (buffers instanceof TString uri) {
                byte[] data = CanvasLib.DataUri.decode(uri.getValue());
                try (AudioInputStream in = AudioSystem.getAudioInputStream(new ByteArrayInputStream(data))) {
                    AudioFormat format = in.getFormat();
                    return new SoundObject(format, in.readAllBytes());
                }
                catch (UnsupportedAudioFileException e) {
                    // e.g. MP3, which Java can not decode: the sound is silent
                    System.err.println("audio: the format of the sound is not supported (supported are WAV, AIFF and AU); it is not played");
                    return new SoundObject(new AudioFormat(8000, 16, 1, true, false), new byte[0]);
                }
            }
            if (!(buffers instanceof TArray channels) || channels.getValue().isEmpty()) {
                env.reportRuntimeError(mismatch("audio.Sound", "buffers", "an Array of channels (Arrays of numbers) or a data URI", buffers));
                return null;
            }
            if (!isNumber(args.get(1))) {
                env.reportRuntimeError("argument 'sampleRate' of audio.Sound is required for sample buffers and must be a number");
                return null;
            }
            double rate = number(args.get(1));
            if (rate < 3000 || rate > 768000) {
                env.reportRuntimeError("the sample rate of audio.Sound must be in the range 3000 to 768000 Hz");
                return null;
            }
            int channelCount = channels.getValue().size();
            List<List<TObject>> samples = new ArrayList<>();
            int length = -1;
            for (TObject channel : channels.getValue()) {
                if (!(channel instanceof TArray array)) {
                    env.reportRuntimeError("the channels of audio.Sound must be Arrays of numbers");
                    return null;
                }
                if (length >= 0 && array.getValue().size() != length) {
                    env.reportRuntimeError("all channels of audio.Sound must have the same length");
                    return null;
                }
                length = array.getValue().size();
                samples.add(array.getValue());
            }
            byte[] pcm = new byte[length * channelCount * 2];
            int pos = 0;
            for (int i = 0; i < length; i++) {
                for (List<TObject> channel : samples) {
                    TObject sample = channel.get(i);
                    if (!isNumber(sample)) {
                        env.reportRuntimeError("the samples of audio.Sound must be numbers");
                        return null;
                    }
                    double v = Math.max(-1, Math.min(1, number(sample)));
                    short s = (short) Math.round(v * Short.MAX_VALUE);
                    pcm[pos++] = (byte) (s & 0xFF);
                    pcm[pos++] = (byte) ((s >> 8) & 0xFF);
                }
            }
            AudioFormat format = new AudioFormat((float) rate, 16, channelCount, true, false);
            return new SoundObject(format, pcm);
        }
        catch (IOException | IllegalArgumentException e) {
            env.reportRuntimeError("can not create an audio.Sound: " + e.getMessage());
            return null;
        }
    }

    private static Clip open(Environment env, AudioFormat format, byte[] data) {
        try {
            Clip clip = AudioSystem.getClip();
            clip.open(format, data, 0, data.length);
            TscriptVM vm = env.getCurrentThread().getVM();
            List<Clip> list = clips.computeIfAbsent(vm, v -> {
                List<Clip> created = Collections.synchronizedList(new ArrayList<>());
                v.addTerminationListener(terminated -> {
                    synchronized (created) {
                        for (Clip c : created) c.close();
                        created.clear();
                    }
                });
                return created;
            });
            list.add(clip);
            clip.addLineListener(event -> {
                if (event.getType() == LineEvent.Type.STOP && !clip.isRunning() && clip.getFramePosition() >= clip.getFrameLength()) {
                    clip.close();
                    list.remove(clip);
                }
            });
            return clip;
        }
        catch (LineUnavailableException | IllegalArgumentException | SecurityException e) {
            synchronized (AudioLib.class) {
                if (!warned) {
                    warned = true;
                    System.err.println("audio: no audio output available (" + e.getMessage() + "); sounds are not played");
                }
            }
            return null;
        }
    }

    /** An audio.Sound object. */
    public static final class SoundObject implements TObject {

        private final AudioFormat format;
        private final byte[] data;
        private Clip loop;
        private boolean looping;
        private final List<Member> members;

        SoundObject(AudioFormat format, byte[] data) {
            this.format = format;
            this.data = data;
            this.members = List.of(
                    member("audio.Sound.play", (env, args) -> {
                        Clip clip = open(env, format, data);
                        if (clip != null) clip.start();
                        return Null.INSTANCE;
                    }),
                    member("audio.Sound.startLoop", (env, args) -> {
                        synchronized (this) {
                            if (!looping) {
                                looping = true;
                                loop = open(env, format, data);
                                if (loop != null) loop.loop(Clip.LOOP_CONTINUOUSLY);
                            }
                        }
                        return Null.INSTANCE;
                    }),
                    member("audio.Sound.stopLoop", (env, args) -> {
                        synchronized (this) {
                            looping = false;
                            if (loop != null) {
                                loop.stop();
                                loop.close();
                                loop = null;
                            }
                        }
                        return Null.INSTANCE;
                    }),
                    member("audio.Sound.looping", (env, args) -> {
                        synchronized (this) {
                            return TBoolean.of(looping);
                        }
                    }));
        }

        @Override
        public Type getType() {
            return SOUND;
        }

        @Override
        public Iterable<Member> getMembers() {
            return members;
        }

        @Override
        public String toString() {
            return getDisplayName();
        }
    }
}
