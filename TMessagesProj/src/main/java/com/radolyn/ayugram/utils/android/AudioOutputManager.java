/*
 * This is the source code of AyuGram for Android.
 *
 * We do not and cannot prevent the use of our code,
 * but be respectful and credit the original author.
 *
 * Copyright @Radolyn, 2026
 *
 * Licensed under the GNU GPL v. 3 or later, with the additional terms
 * in ADDITIONAL_TERMS.md at the root of the repository.
 */

package com.radolyn.ayugram.utils.android;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.Build;

import com.exteragram.messenger.badges.BadgesController;

import org.telegram.messenger.UserConfig;

public class AudioOutputManager {
    private final AudioManager audioManager;
    private final float modifier;

    private int originalMode;
    private boolean originalSpeakerphoneOn;
    private AudioFocusRequest audioFocusRequest;
    private int originalVolume;
    private int maxVolume;


    public AudioOutputManager(Context context) {
        audioManager = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);

        float modifier;
        try {
            var bypass = BadgesController.INSTANCE.isDeveloper(UserConfig.getInstance(UserConfig.selectedAccount).getCurrentUser());
            if (!bypass) {
                bypass = BadgesController.INSTANCE.isAyuModerator(UserConfig.getInstance(UserConfig.selectedAccount).getCurrentUser());
            }

            modifier = bypass ? 0.1f : 0.7f;
        } catch (Exception e) {
            modifier = 0.7f;
        }
        this.modifier = modifier;
    }

    public void increaseVolume() {
        try {
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, maxVolume, 0);
        } catch (Exception e) {
        }
    }

    public void decreaseVolume() {
        try {
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, originalVolume, 0);
        } catch (Exception e) {
        }
    }

    public void switchToSpeaker() {
        originalMode = audioManager.getMode();
        originalSpeakerphoneOn = audioManager.isSpeakerphoneOn();
        originalVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
        maxVolume = (int) (audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC) * modifier);

        audioManager.setMode(AudioManager.MODE_IN_COMMUNICATION);
        audioManager.setSpeakerphoneOn(true);
    }

    public void revertAudioOutput() {
        audioManager.setMode(originalMode);
        audioManager.setSpeakerphoneOn(originalSpeakerphoneOn);
    }

    private void requestAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            AudioAttributes playbackAttributes = new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build();

            audioFocusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(playbackAttributes)
                    .setOnAudioFocusChangeListener(focusChange -> {
                    })
                    .build();

            audioManager.requestAudioFocus(audioFocusRequest);
        } else {
            audioManager.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
        }
    }

    private void abandonAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (audioFocusRequest != null) {
                audioManager.abandonAudioFocusRequest(audioFocusRequest);
            }
        } else {
            audioManager.abandonAudioFocus(null);
        }
    }

    public void beforePlay() {
        requestAudioFocus();
        switchToSpeaker();
    }

    public void afterPlay() {
        revertAudioOutput();
        abandonAudioFocus();
    }
}
