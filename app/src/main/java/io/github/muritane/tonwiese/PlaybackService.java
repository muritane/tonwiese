package io.github.muritane.tonwiese;

import android.content.SharedPreferences;
import android.content.Intent;
import android.app.PendingIntent;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import androidx.annotation.OptIn;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.session.MediaSession;
import androidx.media3.session.MediaSessionService;

/** Timer and playback share the same service, independent of the activity. */
@OptIn(markerClass = UnstableApi.class)
public class PlaybackService extends MediaSessionService {
 static final String TIMER = "sleep_timer";
 static final String DEADLINE = "deadline";
 static final String FINISH = "finish";
 static final String WAITING = "waiting";
 static final String TIMER_PRESET = "preset";
 static final String TIMER_CUSTOM = "custom_minutes";
 private static final long SAVE_INTERVAL_MS = 5000;
 private MediaSession session;
 private ExoPlayer player;
 private SharedPreferences timer;
 private PlaybackState playbackState;
 private final Handler handler = new Handler(Looper.getMainLooper());
 private final Runnable expiry = this::checkTimer;
 private final Runnable saveProgress = new Runnable() {
  @Override public void run() {
   playbackState.save(player, false);
   if (player.isPlaying()) handler.postDelayed(this, SAVE_INTERVAL_MS);
  }
 };
 private final SharedPreferences.OnSharedPreferenceChangeListener timerListener =
     (prefs, key) -> { if (DEADLINE.equals(key)) scheduleTimer(); };

 @Override public void onCreate() {
  super.onCreate();
  player = new ExoPlayer.Builder(this).build();
  player.setAudioAttributes(new AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
      .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true);
  player.setHandleAudioBecomingNoisy(true);
  player.setWakeMode(C.WAKE_MODE_LOCAL);
  timer = getSharedPreferences(TIMER, MODE_PRIVATE);
  // A timer belongs to the current playback session, not a future process.
  timer.edit().remove(DEADLINE).remove(WAITING).apply();
  timer.registerOnSharedPreferenceChangeListener(timerListener);
  playbackState = new PlaybackState(this);
  playbackState.restoreModes(player);
  player.addListener(new Player.Listener() {
   @Override public void onIsPlayingChanged(boolean playing) {
    handler.removeCallbacks(saveProgress);
    if (playing) handler.postDelayed(saveProgress, SAVE_INTERVAL_MS);
   }
   @Override public void onEvents(Player source, Player.Events events) {
    if (events.containsAny(Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION,
        Player.EVENT_POSITION_DISCONTINUITY, Player.EVENT_PLAY_WHEN_READY_CHANGED,
        Player.EVENT_PLAYBACK_STATE_CHANGED, Player.EVENT_IS_PLAYING_CHANGED,
        Player.EVENT_REPEAT_MODE_CHANGED, Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED)) {
     playbackState.save(source, events.contains(Player.EVENT_TIMELINE_CHANGED));
    }
   }
   @Override public void onPlayWhenReadyChanged(boolean ready, int reason) {
    if (!ready && timer.getBoolean(WAITING, false)) clearTimer();
    else if (ready) checkTimer();
   }
   @Override public void onPlaybackStateChanged(int state) {
    if (state == Player.STATE_ENDED && timer.getBoolean(WAITING, false)) clearTimer();
   }
  });
  Intent openApp = new Intent(this, MainActivity.class)
      .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
  PendingIntent sessionActivity = PendingIntent.getActivity(this, 0, openApp,
      PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
  session = new MediaSession.Builder(this, player).setSessionActivity(sessionActivity).build();
 }

 private void scheduleTimer() {
  handler.removeCallbacks(expiry);
  player.setPauseAtEndOfMediaItems(false);
  timer.edit().putBoolean(WAITING, false).apply();
  checkTimer();
 }
 private void checkTimer() {
  long deadline = timer.getLong(DEADLINE, 0);
  handler.removeCallbacks(expiry);
  if (deadline <= 0 || timer.getBoolean(WAITING, false)) return;
  long remaining = deadline - SystemClock.elapsedRealtime();
  if (remaining > 0) {
   handler.postDelayed(expiry, remaining);
   return;
  }
  if (timer.getBoolean(FINISH, false) && player.getPlayWhenReady()
      && player.getCurrentMediaItem() != null
      && player.getPlaybackState() != Player.STATE_ENDED) {
   timer.edit().putBoolean(WAITING, true).apply();
   player.setPauseAtEndOfMediaItems(true);
  } else {
   clearTimer();
   player.pause();
  }
 }
 private void clearTimer() {
  handler.removeCallbacks(expiry);
  // Reset the state before notifying any listeners.
  timer.edit().remove(DEADLINE).putBoolean(WAITING, false).apply();
  player.setPauseAtEndOfMediaItems(false);
 }
 @Override public MediaSession onGetSession(MediaSession.ControllerInfo info) { return session; }
 @Override public void onDestroy() {
  handler.removeCallbacks(expiry);
  handler.removeCallbacks(saveProgress);
  if (player != null) playbackState.save(player, false);
  if (timer != null) {
   timer.unregisterOnSharedPreferenceChangeListener(timerListener);
   timer.edit().remove(DEADLINE).remove(WAITING).apply();
  }
  if (session != null) { player.release(); session.release(); }
  super.onDestroy();
 }
}
