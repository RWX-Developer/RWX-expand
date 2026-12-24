package com.corrodinggames.rts.gameFramework;

/* Core music track retained for legacy callers. */
public class AndroidMusicTrack extends MusicTrack {

    /* JADX INFO: renamed from: a */
    AndroidMusic music;

    /* JADX INFO: renamed from: b */
    AndroidMusicFactory factory;
    boolean playing;
    float volume;

    public AndroidMusicTrack(AndroidMusicFactory androidMusicFactory) {
        this.factory = androidMusicFactory;
        androidMusicFactory.playingPlayers.add(this);
    }

    @Override
    public void setMusic(Music music) {
        this.music = (AndroidMusic) music;
    }

    @Override
    public void load(boolean z) {
        this.playing = true;
    }

    @Override
    public void pause() {
        this.playing = false;
    }

    @Override
    public void play() {
        this.playing = true;
    }

    @Override
    public boolean isPlaying() {
        return this.playing;
    }

    @Override
    public void stop() {
        this.playing = false;
    }

    @Override
    public void dispose() {
        this.playing = false;
        this.factory.playingPlayers.remove(this);
    }

    @Override
    public void setVolume(float f) {
        this.volume = f;
    }
}
