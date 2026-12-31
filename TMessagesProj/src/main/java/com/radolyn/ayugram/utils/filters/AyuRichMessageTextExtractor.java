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

package com.radolyn.ayugram.utils.filters;

import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_iv;
import org.telegram.tlgen.*;

public final class AyuRichMessageTextExtractor {
    private static final int MAX_NESTING_DEPTH = 16;

    private AyuRichMessageTextExtractor() {
    }

    public static String extract(TLGen_RichMessage richMessage) {
        if (richMessage == null) {
            return "";
        }

        var result = new StringBuilder();
        appendBlocks(result, richMessage.blocks, 0);
        appendDocumentMetadata(result, richMessage);
        return result.toString();
    }

    private static void appendBlocks(StringBuilder result, Iterable<TL_iv.PageBlock> blocks, int depth) {
        if (blocks == null || depth > MAX_NESTING_DEPTH) {
            return;
        }

        for (var block : blocks) {
            appendBlock(result, block, depth);
        }
    }

    private static void appendBlock(StringBuilder result, TL_iv.PageBlock block, int depth) {
        if (block == null || depth > MAX_NESTING_DEPTH) {
            return;
        }

        appendRichTextLine(result, block.text, depth);

        if (block instanceof TL_iv.pageBlockAuthorDate authorDate) {
            appendRichTextLine(result, authorDate.author, depth);
        } else if (block instanceof TL_iv.pageBlockBlockquote blockquote) {
            appendRichTextLine(result, blockquote.caption, depth);
        } else if (block instanceof TL_iv.pageBlockBlockquoteBlocks blockquote) {
            appendBlocks(result, blockquote.blocks, depth + 1);
            appendRichTextLine(result, blockquote.caption, depth);
        } else if (block instanceof TL_iv.pageBlockPullquote pullquote) {
            appendRichTextLine(result, pullquote.caption, depth);
        } else if (block instanceof TL_iv.pageBlockCover cover) {
            appendBlock(result, cover.cover, depth + 1);
        } else if (block instanceof TL_iv.pageBlockList list) {
            appendList(result, list, depth + 1);
        } else if (block instanceof TL_iv.pageBlockOrderedList list) {
            appendOrderedList(result, list, depth + 1);
        } else if (block instanceof TL_iv.pageBlockTable table) {
            appendTable(result, table, depth + 1);
        } else if (block instanceof TL_iv.pageBlockDetails details) {
            appendRichTextLine(result, details.title, depth);
            appendBlocks(result, details.blocks, depth + 1);
        } else if (block instanceof TL_iv.pageBlockRelatedArticles relatedArticles) {
            appendRelatedArticles(result, relatedArticles, depth);
        } else if (block instanceof TL_iv.pageBlockEmbedPost embedPost) {
            appendLine(result, embedPost.author);
            appendLine(result, embedPost.url);
            appendBlocks(result, embedPost.blocks, depth + 1);
        } else if (block instanceof TL_iv.pageBlockEmbed embed) {
            appendLine(result, embed.url);
        } else if (block instanceof TL_iv.pageBlockPhoto photo) {
            appendLine(result, photo.url);
        } else if (block instanceof TL_iv.pageBlockCollage collage) {
            appendBlocks(result, collage.items, depth + 1);
        } else if (block instanceof TL_iv.pageBlockSlideshow slideshow) {
            appendBlocks(result, slideshow.items, depth + 1);
        } else if (block instanceof TL_iv.pageBlockChannel channelBlock) {
            if (channelBlock.channel != null) {
                appendLine(result, channelBlock.channel.title);
                appendLine(result, channelBlock.channel.username);
            }
        } else if (block instanceof TL_iv.pageBlockMath math) {
            appendLine(result, math.source);
        }

        appendCaption(result, block.caption, depth);
    }

    private static void appendList(StringBuilder result, TL_iv.pageBlockList list, int depth) {
        if (list.items == null || depth > MAX_NESTING_DEPTH) {
            return;
        }

        for (var item : list.items) {
            if (item instanceof TLGen_PageListItem_pageListItemText textItem) {
                appendRichTextLine(result, textItem.text, depth);
            } else if (item instanceof TLGen_PageListItem_pageListItemBlocks blocksItem) {
                appendBlocks(result, blocksItem.blocks, depth);
            }
        }
    }

    private static void appendOrderedList(StringBuilder result, TL_iv.pageBlockOrderedList list, int depth) {
        if (list.items == null || depth > MAX_NESTING_DEPTH) {
            return;
        }

        for (var item : list.items) {
            if (item instanceof TLGen_PageListOrderedItem_pageListOrderedItemText textItem) {
                appendRichTextLine(result, textItem.num, textItem.text, depth);
            } else if (item instanceof TLGen_PageListOrderedItem_pageListOrderedItemBlocks blocksItem) {
                appendLine(result, blocksItem.num);
                appendBlocks(result, blocksItem.blocks, depth);
            }
        }
    }

    private static void appendTable(StringBuilder result, TL_iv.pageBlockTable table, int depth) {
        appendRichTextLine(result, table.title, depth);
        if (table.rows == null || depth > MAX_NESTING_DEPTH) {
            return;
        }

        for (var row : table.rows) {
            if (row == null || row.cells == null) {
                continue;
            }
            for (var cell : row.cells) {
                if (cell != null) {
                    appendRichTextLine(result, cell.text, depth);
                }
            }
        }
    }

    private static void appendRelatedArticles(StringBuilder result, TL_iv.pageBlockRelatedArticles block, int depth) {
        appendRichTextLine(result, block.title, depth);
        if (block.articles == null) {
            return;
        }

        for (var article : block.articles) {
            if (article == null) {
                continue;
            }
            appendLine(result, article.title);
            appendLine(result, article.description);
            appendLine(result, article.author);
            appendLine(result, article.url);
        }
    }

    private static void appendCaption(StringBuilder result, TLGen_PageCaption caption, int depth) {
        if (caption == null) {
            return;
        }

        appendRichTextLine(result, caption.text, depth);
        appendRichTextLine(result, caption.credit, depth);
    }

    private static void appendRichTextLine(StringBuilder result, TL_iv.RichText richText, int depth) {
        appendRichTextLine(result, null, richText, depth);
    }

    private static void appendRichTextLine(StringBuilder result, String prefix, TL_iv.RichText richText, int depth) {
        if (richText == null || depth > MAX_NESTING_DEPTH) {
            return;
        }

        var visibleText = new StringBuilder();
        var metadata = new StringBuilder();
        appendRichText(visibleText, metadata, richText, depth);

        if (prefix != null && !prefix.isEmpty()) {
            if (!prefix.endsWith(".")) {
                prefix += ".";
            }
            visibleText.insert(0, prefix + " ");
        }

        appendLine(result, visibleText);
        appendLine(result, metadata);
    }

    private static void appendRichText(StringBuilder visibleText, StringBuilder metadata, TL_iv.RichText richText, int depth) {
        if (richText == null || depth > MAX_NESTING_DEPTH) {
            return;
        }

        if (richText instanceof TL_iv.textPlain plain) {
            appendRaw(visibleText, plain.text);
        } else if (richText instanceof TL_iv.textConcat concat) {
            if (concat.texts != null) {
                for (var child : concat.texts) {
                    appendRichText(visibleText, metadata, child, depth + 1);
                }
            }
        } else if (richText instanceof TL_iv.textMath math) {
            appendRaw(visibleText, math.source);
        } else if (richText instanceof TL_iv.textCustomEmoji customEmoji) {
            appendRaw(visibleText, customEmoji.alt);
        } else if (richText instanceof TL_iv.textDiff diff) {
            appendRichText(visibleText, metadata, diff.text, depth + 1);
        } else {
            appendRichText(visibleText, metadata, richText.text, depth + 1);
        }

        if (richText instanceof TL_iv.textUrl url) {
            appendLine(metadata, url.url);
        } else if (richText instanceof TL_iv.textEmail email) {
            appendLine(metadata, email.email);
        } else if (richText instanceof TL_iv.textPhone phone) {
            appendLine(metadata, phone.phone);
        }
    }

    private static void appendDocumentMetadata(StringBuilder result, TLGen_RichMessage richMessage) {
        if (richMessage.documents == null) {
            return;
        }

        for (var document : richMessage.documents) {
            if (document == null || document.attributes == null) {
                continue;
            }
            for (var attribute : document.attributes) {
                if (attribute instanceof TLRPC.TL_documentAttributeFilename filename) {
                    appendLine(result, filename.file_name);
                } else if (attribute instanceof TLRPC.TL_documentAttributeAudio audio) {
                    appendLine(result, audio.performer);
                    appendLine(result, audio.title);
                }
            }
        }
    }

    private static void appendRaw(StringBuilder result, CharSequence value) {
        if (value != null && value.length() > 0) {
            result.append(value);
        }
    }

    private static void appendLine(StringBuilder result, CharSequence value) {
        if (value == null || value.length() == 0) {
            return;
        }

        if (result.length() > 0 && result.charAt(result.length() - 1) != '\n') {
            result.append('\n');
        }
        result.append(value);
        if (result.charAt(result.length() - 1) != '\n') {
            result.append('\n');
        }
    }
}
