/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.voip;

import android.util.LongSparseArray;
import android.util.SparseIntArray;

import org.telegram.messenger.ChatObject;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.UserObject;
import org.telegram.messenger.voip.NativeInstance;
import org.telegram.messenger.voip.VoIPService;
import org.telegram.tgnet.TLObject;
import org.telegram.tlgen.*;

public final class GroupCallVolume {
    public final boolean localOnly;
    private final LongSparseArray<Integer> volumes = new LongSparseArray<>();
    private final LongSparseArray<Boolean> muted = new LongSparseArray<>();
    private final LongSparseArray<Boolean> pendingRestores = new LongSparseArray<>();
    private final SparseIntArray serverVolumes = new SparseIntArray();

    public GroupCallVolume(boolean localOnly) {
        this.localOnly = localOnly;
    }

    public static boolean hasAudioSource(TLGen_GroupCallParticipant participant) {
        return participant.source != 0 || participant.presentation != null && participant.presentation.audio_source != 0;
    }

    public boolean isMuted(long peerId) {
        return muted.get(peerId) != null;
    }

    public int get(long peerId, int serverVolume) {
        if (isMuted(peerId)) {
            return 0;
        }
        Integer local = volumes.get(peerId);
        return local != null ? local : serverVolume;
    }

    public boolean blocksEdit(TLObject object, Boolean mute, Integer volume) {
        return localOnly && (mute != null || volume != null)
                && !(object instanceof TLGen_User && UserObject.isUserSelf((TLGen_User) object));
    }

    public boolean canAdjust(VoIPService service, TLGen_GroupCallParticipant participant, long peerId) {
        return this == service.getGroupCallVolume() && participant != null && peerId != 0 && peerId != service.getSelfId()
                && !participant.self && !participant.muted_by_you && (!participant.muted || participant.can_self_unmute);
    }

    private boolean needsUpdate(long peerId) {
        return isMuted(peerId) || volumes.get(peerId) != null || pendingRestores.get(peerId) != null;
    }

    private static int serverVolume(TLGen_GroupCallParticipant participant) {
        return participant.muted_by_you ? 0 : ChatObject.getParticipantVolume(participant);
    }

    public void onVolumeApplied(TLGen_GroupCallParticipant participant, int volume) {
        pendingRestores.remove(MessageObject.getPeerId(participant.peer));
        if (!localOnly) {
            return;
        }
        int server = serverVolume(participant);
        rememberSources(participant, server, volume != server);
    }

    private void rememberSources(TLGen_GroupCallParticipant participant, int server, boolean changed) {
        rememberSource(participant.source, server, changed);
        if (participant.presentation != null) {
            rememberSource(participant.presentation.audio_source, server, changed);
        }
    }

    private void rememberSource(int source, int server, boolean changed) {
        if (source == 0) {
            return;
        }
        if (changed) {
            serverVolumes.put(source, server);
        } else {
            serverVolumes.delete(source);
        }
    }

    public GroupCallVolume reset(boolean localOnly, ChatObject.Call call, NativeInstance instance) {
        GroupCallVolume next = new GroupCallVolume(localOnly);
        next.markForRestore(pendingRestores);
        next.markForRestore(volumes);
        next.markForRestore(muted);
        if (instance != null) {
            for (int i = 0; i < serverVolumes.size(); i++) {
                int source = serverVolumes.keyAt(i);
                if (call.participantsBySources.get(source) == null && call.participantsByVideoSources.get(source) == null
                        && call.participantsByPresentationSources.get(source) == null) {
                    instance.setVolume(source, serverVolumes.valueAt(i) / 10000.0);
                }
            }
        }
        return next;
    }

    private void markForRestore(LongSparseArray<?> peers) {
        for (int i = 0; i < peers.size(); i++) {
            pendingRestores.put(peers.keyAt(i), true);
        }
    }

    public boolean reapply(VoIPService service, long peerId) {
        if (!needsUpdate(peerId)) {
            return false;
        }
        return applyParticipant(service, service.groupCall.participants.get(peerId), peerId);
    }

    public boolean applyParticipant(VoIPService service, TLGen_GroupCallParticipant participant, long peerId) {
        if (participant == null || participant.self || !hasAudioSource(participant)) {
            return false;
        }
        if (!participant.muted || participant.can_self_unmute || pendingRestores.get(peerId) != null) {
            service.setParticipantVolume(participant, service.getPlaybackVolume(participant));
            return true;
        }
        if (needsUpdate(peerId)) {
            rememberSources(participant, serverVolume(participant), true);
        }
        return false;
    }

    public void previewVolume(VoIPService service, TLGen_GroupCallParticipant participant, int volume) {
        service.setParticipantVolume(participant, volume);
        pendingRestores.put(MessageObject.getPeerId(participant.peer), true);
    }

    public void setVolume(VoIPService service, TLGen_GroupCallParticipant participant, int volume) {
        long peerId = MessageObject.getPeerId(participant.peer);
        if (volume == 0) {
            muted.put(peerId, true);
        } else {
            muted.remove(peerId);
            volumes.put(peerId, volume);
        }
        apply(service, participant);
    }

    public void toggleMuteOrReset(VoIPService service, TLGen_GroupCallParticipant participant, boolean reset) {
        long peerId = MessageObject.getPeerId(participant.peer);
        if (reset || isMuted(peerId)) {
            muted.remove(peerId);
            if (reset) {
                volumes.remove(peerId);
            }
        } else {
            muted.put(peerId, true);
        }
        apply(service, participant);
    }

    private void apply(VoIPService service, TLGen_GroupCallParticipant participant) {
        service.setParticipantVolume(participant, service.getPlaybackVolume(participant));
        NotificationCenter.getInstance(service.getAccount()).postNotificationName(
                NotificationCenter.groupCallUpdated, service.groupCall.chatId, service.groupCall.call.id, false);
    }
}
