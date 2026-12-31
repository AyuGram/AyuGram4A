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

package com.radolyn.ayugram.utils;

import com.radolyn.ayugram.controllers.AyuMapper;
import com.radolyn.ayugram.utils.seq.AyuSequentialUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_iv;
import org.telegram.tlgen.*;

import java.io.File;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class AyuRichForward {
    private static final int MAX_NESTING_DEPTH = 16;

    private AyuRichForward() {
    }

    public static boolean canForward(int currentAccount, MessageObject message, long peer) {
        if (message == null || message.messageOwner == null) {
            return false;
        }

        if (DialogObject.isEncryptedDialog(peer)) {
            return false;
        }

        var richMessage = message.messageOwner.rich_message;
        if (richMessage == null || richMessage.blocks.isEmpty()) {
            return false;
        }

        return MessagesController.getInstance(currentAccount).richEditorAllowed();
    }

    public static TLGen_RichMessage prepare(int currentAccount, MessageObject message, ArrayList<TLGen_InputUser> outUsers) {
        var rich = clone(message.messageOwner.rich_message);
        if (rich == null) {
            AyuLog.w("failed to clone rich message " + message.getId());
            return null;
        }

        var toBeDownloaded = new ArrayList<TLObject>();
        for (var photo : rich.photos) {
            if (getExistingFile(currentAccount, getPhotoSize(photo)) == null) {
                toBeDownloaded.add(photo);
            }
        }
        for (var document : rich.documents) {
            if (getExistingFile(currentAccount, document) == null) {
                toBeDownloaded.add(document);
            }
        }

        AyuSequentialUtils.loadMediaSync(currentAccount, message, toBeDownloaded);

        var photos = new LinkedHashMap<Long, TLRPC.Photo>();
        for (var photo : rich.photos) {
            var uploaded = upload(currentAccount, photo);
            if (uploaded != null) {
                photos.put(photo.id, uploaded);
            }
        }

        var documents = new LinkedHashMap<Long, TLRPC.Document>();
        for (var document : rich.documents) {
            var uploaded = upload(currentAccount, document);
            if (uploaded != null) {
                documents.put(document.id, uploaded);
            }
        }

        var blocks = remap(rich.blocks, photos, documents, 0);
        if (blocks.isEmpty()) {
            return null;
        }

        rich.blocks = blocks;
        rich.photos = new ArrayList<>(photos.values());
        rich.documents = new ArrayList<>(documents.values());

        var seen = new IdentityHashMap<Object, Boolean>();
        for (var block : rich.blocks) {
            sanitizeObject(currentAccount, block, outUsers, seen);
        }

        return rich;
    }

    private static TL_iv.RichText sanitizeText(int currentAccount, TL_iv.RichText text, ArrayList<TLGen_InputUser> users) {
        if (text == null) {
            return null;
        }

        if (text instanceof TL_iv.textImage) {
            return new TL_iv.textEmpty();
        }

        if (text instanceof TL_iv.textPhone || text instanceof TL_iv.textEmail || text instanceof TL_iv.textAnchor
                || text instanceof TL_iv.textMention || text instanceof TL_iv.textHashtag || text instanceof TL_iv.textBotCommand
                || text instanceof TL_iv.textCashtag || text instanceof TL_iv.textAutoUrl || text instanceof TL_iv.textAutoEmail
                || text instanceof TL_iv.textAutoPhone || text instanceof TL_iv.textBankCard) {
            return text.text == null ? new TL_iv.textEmpty() : sanitizeText(currentAccount, text.text, users);
        }

        if (text instanceof TL_iv.textDiff diff) {
            return diff.text == null ? new TL_iv.textEmpty() : sanitizeText(currentAccount, diff.text, users);
        }

        if (text instanceof TL_iv.textMentionName mention) {
            var inputUser = MessagesController.getInstance(currentAccount).getInputUser(mention.user_id);
            if (inputUser instanceof TLGen_InputUser_inputUserEmpty) {
                return mention.text == null ? new TL_iv.textEmpty() : sanitizeText(currentAccount, mention.text, users);
            }

            inputUser.user_id = mention.user_id;

            var known = false;
            for (var user : users) {
                if (user.user_id == mention.user_id) {
                    known = true;
                    break;
                }
            }
            if (!known) {
                users.add(inputUser);
            }
        }

        if (text instanceof TL_iv.textUrl) {
            text.webpage_id = 0;
        }

        if (text.text != null) {
            text.text = sanitizeText(currentAccount, text.text, users);
        }
        for (int i = 0; i < text.texts.size(); i++) {
            text.texts.set(i, sanitizeText(currentAccount, text.texts.get(i), users));
        }

        return text;
    }

    private static void sanitizeObject(int currentAccount, Object obj, ArrayList<TLGen_InputUser> users, IdentityHashMap<Object, Boolean> seen) {
        if (obj == null || seen.put(obj, Boolean.TRUE) != null) {
            return;
        }

        for (var field : obj.getClass().getFields()) {
            if (Modifier.isStatic(field.getModifiers())) {
                continue;
            }

            try {
                var value = field.get(obj);
                if (value instanceof TL_iv.RichText richText) {
                    field.set(obj, sanitizeText(currentAccount, richText, users));
                } else if (value instanceof List<?> list) {
                    for (int i = 0; i < list.size(); i++) {
                        var item = list.get(i);
                        if (item instanceof TL_iv.RichText richText) {
                            //noinspection unchecked
                            ((List<Object>) list).set(i, sanitizeText(currentAccount, richText, users));
                        } else if (item instanceof TLObject && item.getClass().getEnclosingClass() == TL_iv.class) {
                            sanitizeObject(currentAccount, item, users, seen);
                        }
                    }
                } else if (value instanceof TLObject && value.getClass().getEnclosingClass() == TL_iv.class) {
                    sanitizeObject(currentAccount, value, users, seen);
                }
            } catch (IllegalAccessException ignored) {
            }
        }
    }

    private static TLGen_RichMessage clone(TLGen_RichMessage richMessage) {
        var serialized = AyuMapper.serializeSingle(richMessage);
        if (serialized == null || serialized.length == 0) {
            return null;
        }

        return AyuMapper.deserializeSingle(serialized, buffer -> TLGen_RichMessage.TLdeserialize(buffer, buffer.readInt32(false), false));
    }

    private static TLRPC.Photo upload(int currentAccount, TLRPC.Photo photo) {
        var file = getExistingFile(currentAccount, getPhotoSize(photo));
        if (file == null) {
            AyuLog.w("no local file for rich message photo " + photo.id);
            return null;
        }

        var inputFile = AyuSequentialUtils.uploadFileSync(currentAccount, file.getAbsolutePath(), true, ConnectionsManager.FileTypePhoto);
        if (inputFile == null) {
            return null;
        }

        var media = new TLRPC.TL_inputMediaUploadedPhoto();
        media.file = inputFile;

        var uploaded = AyuSequentialUtils.uploadMediaSync(currentAccount, media);
        return uploaded instanceof TLRPC.TL_messageMediaPhoto ? uploaded.photo : null;
    }

    private static TLRPC.Document upload(int currentAccount, TLRPC.Document document) {
        var file = getExistingFile(currentAccount, document);
        if (file == null) {
            AyuLog.w("no local file for rich message document " + document.id);
            return null;
        }

        var fileType = MessageObject.isVideoDocument(document) ? ConnectionsManager.FileTypeVideo :
                MessageObject.isMusicDocument(document) || MessageObject.isVoiceDocument(document) ? ConnectionsManager.FileTypeAudio :
                        ConnectionsManager.FileTypeFile;
        var inputFile = AyuSequentialUtils.uploadFileSync(currentAccount, file.getAbsolutePath(), false, fileType);
        if (inputFile == null) {
            return null;
        }

        var media = new TLRPC.TL_inputMediaUploadedDocument();
        media.file = inputFile;
        media.mime_type = document.mime_type;
        media.attributes.addAll(document.attributes);

        var uploaded = AyuSequentialUtils.uploadMediaSync(currentAccount, media);
        return uploaded instanceof TLRPC.TL_messageMediaDocument ? uploaded.document : null;
    }

    private static TLRPC.PhotoSize getPhotoSize(TLRPC.Photo photo) {
        return FileLoader.getClosestPhotoSizeWithSize(photo.sizes, AndroidUtilities.getPhotoSize(true));
    }

    private static File getExistingFile(int currentAccount, TLObject attach) {
        if (attach == null) {
            return null;
        }

        var fileLoader = FileLoader.getInstance(currentAccount);

        var file = fileLoader.getPathToAttach(attach, false);
        if (file != null && file.exists() && file.length() > 0) {
            return file;
        }

        file = fileLoader.getPathToAttach(attach, true);
        return file != null && file.exists() && file.length() > 0 ? file : null;
    }

    private static ArrayList<TL_iv.PageBlock> remap(ArrayList<TL_iv.PageBlock> blocks, Map<Long, TLRPC.Photo> photos, Map<Long, TLRPC.Document> documents, int depth) {
        var result = new ArrayList<TL_iv.PageBlock>(blocks.size());
        if (depth > MAX_NESTING_DEPTH) {
            return result;
        }

        for (var block : blocks) {
            if (remapBlock(block, photos, documents, depth)) {
                result.add(block);
            }
        }

        return result;
    }

    private static boolean remapBlock(TL_iv.PageBlock block, Map<Long, TLRPC.Photo> photos, Map<Long, TLRPC.Document> documents, int depth) {
        if (block == null || depth > MAX_NESTING_DEPTH) {
            return false;
        }

        if (block instanceof TL_iv.pageBlockPhoto photoBlock) {
            var photo = photos.get(photoBlock.photo_id);
            if (photo == null) {
                return false;
            }

            photoBlock.photo_id = photo.id;
            photoBlock.webpage_id = 0;
        } else if (block instanceof TL_iv.pageBlockVideo videoBlock) {
            var document = documents.get(videoBlock.video_id);
            if (document == null) {
                return false;
            }

            videoBlock.video_id = document.id;
        } else if (block instanceof TL_iv.pageBlockAudio audioBlock) {
            var document = documents.get(audioBlock.audio_id);
            if (document == null) {
                return false;
            }

            audioBlock.audio_id = document.id;
        } else if (block instanceof TL_iv.pageBlockEmbedPost embedPostBlock) {
            var photo = photos.get(embedPostBlock.author_photo_id);
            embedPostBlock.author_photo_id = photo == null ? 0 : photo.id;
            embedPostBlock.webpage_id = 0;
            embedPostBlock.blocks = remap(embedPostBlock.blocks, photos, documents, depth + 1);
        } else if (block instanceof TL_iv.pageBlockEmbed embedBlock) {
            if (TLObject.hasFlag(embedBlock.flags, TLObject.FLAG_4)) {
                var photo = photos.get(embedBlock.poster_photo_id);
                if (photo != null) {
                    embedBlock.poster_photo_id = photo.id;
                } else {
                    embedBlock.poster_photo_id = 0;
                    embedBlock.flags = TLObject.setFlag(embedBlock.flags, TLObject.FLAG_4, false);
                }
            }
        } else if (block instanceof TL_iv.pageBlockRelatedArticles relatedArticlesBlock) {
            for (var article : relatedArticlesBlock.articles) {
                article.webpage_id = 0;
                if (TLObject.hasFlag(article.flags, TLObject.FLAG_2)) {
                    var photo = photos.get(article.photo_id);
                    if (photo != null) {
                        article.photo_id = photo.id;
                    } else {
                        article.photo_id = 0;
                        article.flags = TLObject.setFlag(article.flags, TLObject.FLAG_2, false);
                    }
                }
            }
        } else if (block instanceof TL_iv.pageBlockCover coverBlock) {
            return remapBlock(coverBlock.cover, photos, documents, depth + 1);
        } else if (block instanceof TL_iv.pageBlockCollage collageBlock) {
            collageBlock.items = remap(collageBlock.items, photos, documents, depth + 1);
            return !collageBlock.items.isEmpty();
        } else if (block instanceof TL_iv.pageBlockSlideshow slideshowBlock) {
            slideshowBlock.items = remap(slideshowBlock.items, photos, documents, depth + 1);
            return !slideshowBlock.items.isEmpty();
        } else if (block instanceof TL_iv.pageBlockDetails detailsBlock) {
            detailsBlock.blocks = remap(detailsBlock.blocks, photos, documents, depth + 1);
        } else if (block instanceof TL_iv.pageBlockBlockquoteBlocks blockquoteBlock) {
            blockquoteBlock.blocks = remap(blockquoteBlock.blocks, photos, documents, depth + 1);
        } else if (block instanceof TL_iv.pageBlockList listBlock) {
            for (var item : listBlock.items) {
                if (item instanceof TLGen_PageListItem_pageListItemBlocks blocksItem) {
                    blocksItem.blocks = remap(blocksItem.blocks, photos, documents, depth + 1);
                }
            }
        } else if (block instanceof TL_iv.pageBlockOrderedList orderedListBlock) {
            for (var item : orderedListBlock.items) {
                if (item instanceof TLGen_PageListOrderedItem_pageListOrderedItemBlocks blocksItem) {
                    blocksItem.blocks = remap(blocksItem.blocks, photos, documents, depth + 1);
                }
            }
        }

        return true;
    }
}
