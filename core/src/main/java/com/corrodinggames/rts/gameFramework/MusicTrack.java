package com.corrodinggames.rts.gameFramework;

/* JADX INFO: renamed from: com.corrodinggames.rts.gameFramework.as */
/* JADX INFO: loaded from: game-lib.jar:com/corrodinggames/rts/gameFramework/as.class */
public abstract class MusicTrack {
    public abstract void setMusic(Music music);

    public abstract void setVolume(float f);

    public abstract void load(boolean z);

    public abstract void stop();

    public abstract void pause();

    public abstract void play();

    public abstract boolean isPlaying();

    public void setVolumeRange(float f, float f2) {
        setVolume(f);
    }

    public void dispose() {
    }
}
