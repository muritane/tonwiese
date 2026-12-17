package io.github.muritane.tonwiese;

import android.content.Context;
import android.content.SharedPreferences;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import org.json.JSONArray;
import org.json.JSONException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Device-local playback settings and checkpoint. A checkpoint never stores play-when-ready. */
final class PlaybackState {
 private static final String QUEUE = "queue";
 private static final String TRACK = "track";
 private static final String POSITION = "position";
 private static final String SHUFFLE = "shuffle";
 private static final String REPEAT = "repeat";
 private final SharedPreferences prefs;
 private String storedQueue;

 PlaybackState(Context context) {
  prefs = context.getSharedPreferences("playback_state", Context.MODE_PRIVATE);
  storedQueue = prefs.getString(QUEUE, null);
 }

 void restoreModes(Player player) {
  player.setShuffleModeEnabled(prefs.getBoolean(SHUFFLE, false));
  int repeat = prefs.getInt(REPEAT, Player.REPEAT_MODE_OFF);
  switch (repeat) {
   case Player.REPEAT_MODE_ONE: player.setRepeatMode(Player.REPEAT_MODE_ONE); break;
   case Player.REPEAT_MODE_ALL: player.setRepeatMode(Player.REPEAT_MODE_ALL); break;
   default: player.setRepeatMode(Player.REPEAT_MODE_OFF);
  }
 }

 void save(Player player, boolean queueChanged) {
  SharedPreferences.Editor edit = prefs.edit();
  boolean changed = false;
  boolean shuffle = player.getShuffleModeEnabled();
  int repeat = player.getRepeatMode();
  if (shuffle != prefs.getBoolean(SHUFFLE, false)) { edit.putBoolean(SHUFFLE, shuffle); changed = true; }
  if (repeat != prefs.getInt(REPEAT, Player.REPEAT_MODE_OFF)) { edit.putInt(REPEAT, repeat); changed = true; }
  MediaItem item = player.getCurrentMediaItem();
  if (item != null && !item.mediaId.isEmpty()) {
   if (queueChanged || storedQueue == null) {
    JSONArray ids = new JSONArray();
    for (int i = 0; i < player.getMediaItemCount(); i++) ids.put(player.getMediaItemAt(i).mediaId);
    String queue = ids.toString();
    if (!queue.equals(storedQueue)) { storedQueue = queue; edit.putString(QUEUE, queue); changed = true; }
   }
   long position = player.getPlaybackState() == Player.STATE_ENDED
       ? 0 : Math.max(0, player.getCurrentPosition());
   if (!item.mediaId.equals(prefs.getString(TRACK, null)) || position != prefs.getLong(POSITION, -1)) {
    edit.putString(TRACK, item.mediaId).putLong(POSITION, position);
    changed = true;
   }
  }
  if (changed) edit.apply();
 }

 // Resolve only against the current library. Never substitute a different song for a missing one.
 void restoreQueue(Player player, List<MusicLibrary.Track> library, Map<String, String> aliases) {
  if (player.getMediaItemCount() != 0) return;
  String savedTrack = prefs.getString(TRACK, null);
  if (savedTrack == null) return;
  Map<String, MusicLibrary.Track> byId = new HashMap<>();
  for (MusicLibrary.Track track : library) byId.put(track.id, track);
  String currentId = aliases.getOrDefault(savedTrack, savedTrack);
  MusicLibrary.Track current = byId.get(currentId);
  if (current == null) return;

  List<MediaItem> items = new ArrayList<>();
  Set<String> added = new HashSet<>();
  int index = -1;
  try {
   // Read the current preference, not the snapshot held by another component at construction.
   JSONArray saved = new JSONArray(prefs.getString(QUEUE, "[]"));
   for (int i = 0; i < saved.length(); i++) {
    String savedId = saved.getString(i);
    String id = aliases.getOrDefault(savedId, savedId);
    MusicLibrary.Track track = byId.get(id);
    if (track == null || !added.add(id)) continue;
    if (id.equals(currentId)) index = items.size();
    items.add(track.item());
   }
  } catch (JSONException ignored) {
   items.clear();
   index = -1;
  }
  if (index < 0) {
   items.clear();
   items.add(current.item());
   index = 0;
  }
  long position = Math.max(0, prefs.getLong(POSITION, 0));
  if (current.duration > 0) position = Math.min(position, current.duration);
  player.setMediaItems(items, index, position);
  player.prepare(); // A new service starts paused. Do not send play() during restoration.
 }
}
