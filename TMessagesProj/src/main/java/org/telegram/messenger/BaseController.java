package org.telegram.messenger;

import com.radolyn.ayugram.controllers.AyuFilterCacheController;
import com.radolyn.ayugram.controllers.AyuFilterController;
import com.radolyn.ayugram.controllers.AyuGhostController;
import com.radolyn.ayugram.controllers.AyuMessagesController;
import com.radolyn.ayugram.controllers.AyuAttachments;
import com.radolyn.ayugram.controllers.AyuMapper;
import com.radolyn.ayugram.controllers.AyuSpyController;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.ui.Components.Paint.PersistColorPalette;

public class BaseController {

    protected final int currentAccount;
    private AccountInstance parentAccountInstance;

    public BaseController(int num) {
        parentAccountInstance = AccountInstance.getInstance(num);
        currentAccount = num;
    }

    protected final AccountInstance getAccountInstance() {
        return parentAccountInstance;
    }

    protected final AppGlobalConfig getAppGlobalConfig() {
        return getMessagesController().config;
    }

    protected final MessagesController getMessagesController() {
        return parentAccountInstance.getMessagesController();
    }

    protected final ContactsController getContactsController() {
        return parentAccountInstance.getContactsController();
    }

    protected final PersistColorPalette getColorPalette() {
        return parentAccountInstance.getColorPalette();
    }

    protected final MediaDataController getMediaDataController() {
        return parentAccountInstance.getMediaDataController();
    }

    protected final ConnectionsManager getConnectionsManager() {
        return parentAccountInstance.getConnectionsManager();
    }

    protected final LocationController getLocationController() {
        return parentAccountInstance.getLocationController();
    }

    protected final NotificationsController getNotificationsController() {
        return parentAccountInstance.getNotificationsController();
    }

    protected final NotificationCenter getNotificationCenter() {
        return parentAccountInstance.getNotificationCenter();
    }

    protected final UserConfig getUserConfig() {
        return parentAccountInstance.getUserConfig();
    }

    protected final MessagesStorage getMessagesStorage() {
        return parentAccountInstance.getMessagesStorage();
    }

    protected final DownloadController getDownloadController() {
        return parentAccountInstance.getDownloadController();
    }

    protected final SendMessagesHelper getSendMessagesHelper() {
        return parentAccountInstance.getSendMessagesHelper();
    }

    protected final SecretChatHelper getSecretChatHelper() {
        return parentAccountInstance.getSecretChatHelper();
    }

    protected final StatsController getStatsController() {
        return parentAccountInstance.getStatsController();
    }

    protected final FileLoader getFileLoader() {
        return parentAccountInstance.getFileLoader();
    }

    protected final FileRefController getFileRefController() {
        return parentAccountInstance.getFileRefController();
    }

    protected final MemberRequestsController getMemberRequestsController() {
        return parentAccountInstance.getMemberRequestsController();
    }

    protected final AyuMessagesController getAyuMessagesController() {
        return parentAccountInstance.getAyuMessagesController();
    }

    protected final AyuMapper getAyuMapper() {
        return parentAccountInstance.getAyuMapper();
    }

    protected final AyuAttachments getAyuAttachments() {
        return parentAccountInstance.getAyuAttachments();
    }

    protected final AyuFilterController getAyuFilterController() {
        return parentAccountInstance.getAyuFilterController();
    }

    protected final AyuFilterCacheController getAyuFilterCacheController() {
        return parentAccountInstance.getAyuFilterCacheController();
    }

    protected final AyuSpyController getAyuSpyController() {
        return parentAccountInstance.getAyuSpyController();
    }

    protected final AyuGhostController getAyuGhostController() {
        return parentAccountInstance.getAyuGhostController();
    }
}
