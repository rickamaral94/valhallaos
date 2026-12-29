package android.media.audiopolicy;

import android.content.Context;
import android.os.Looper;

/**
 * The part of Android's system API that takes the volume keys, only to compile
 * against: it does not go into the APK, the device has the real one.
 */
public class AudioPolicy {
    private AudioPolicy() {}

    public abstract static class AudioPolicyVolumeCallback {
        public void onVolumeAdjustment(int adjustment) {}
    }

    public static class Builder {
        public Builder(Context context) {}

        public Builder setLooper(Looper looper) {
            return this;
        }

        public Builder setAudioPolicyVolumeCallback(AudioPolicyVolumeCallback callback) {
            return this;
        }

        public AudioPolicy build() {
            throw new RuntimeException("stub");
        }
    }
}
