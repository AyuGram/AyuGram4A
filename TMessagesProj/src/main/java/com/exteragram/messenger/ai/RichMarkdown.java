/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.ai;

import android.text.TextUtils;

import androidx.annotation.Nullable;

import org.telegram.messenger.FileLog;
import org.telegram.tgnet.tl.TL_iv;
import org.telegram.tlgen.*;
import org.telegram.ui.Components.MarkdownParser;

import java.util.ArrayList;

public final class RichMarkdown {

    private RichMarkdown() {
    }

    @Nullable
    public static String toMarkdown(@Nullable TLGen_RichMessage message) {
        if (message == null || message.blocks.isEmpty() || message.photos != null && !message.photos.isEmpty()) {
            return null;
        }
        StringBuilder out = new StringBuilder();
        if (!appendBlocks(message.blocks, out, "")) {
            return null;
        }
        return out.toString().trim();
    }

    @Nullable
    public static TLGen_RichMessage fromMarkdown(@Nullable String source, boolean rtl) {
        if (TextUtils.isEmpty(source)) {
            return null;
        }
        TLGen_RichMessage message = new TLGen_RichMessage();
        message.rtl = rtl;
        try {
            MarkdownParser.parse(source, message.blocks);
        } catch (Throwable t) {
            FileLog.e(t);
            return null;
        }
        return message.blocks.isEmpty() ? null : message;
    }

    private static boolean appendBlocks(ArrayList<TL_iv.PageBlock> blocks, StringBuilder out, String indent) {
        for (int i = 0; i < blocks.size(); i++) {
            if (i > 0) {
                out.append("\n\n");
            }
            if (!appendBlock(blocks.get(i), out, indent)) {
                return false;
            }
        }
        return true;
    }

    private static boolean appendBlock(TL_iv.PageBlock block, StringBuilder out, String indent) {
        int level = headingLevel(block);
        if (level > 0) {
            out.append(indent);
            for (int i = 0; i < level; i++) {
                out.append('#');
            }
            out.append(' ');
            return appendText(block.text, out);
        } else if (block instanceof TL_iv.pageBlockParagraph) {
            out.append(indent);
            return appendText(block.text, out);
        } else if (block instanceof TL_iv.pageBlockPreformatted pre) {
            StringBuilder code = new StringBuilder();
            plain(pre.text, code);
            out.append(indent).append("```").append(pre.language == null ? "" : pre.language).append('\n');
            out.append(indent).append(code.toString().replace("\n", "\n" + indent)).append('\n');
            out.append(indent).append("```");
            return true;
        } else if (block instanceof TL_iv.pageBlockDivider) {
            out.append(indent).append("---");
            return true;
        } else if (block instanceof TL_iv.pageBlockList list) {
            for (int i = 0; i < list.items.size(); i++) {
                if (i > 0) {
                    out.append('\n');
                }
                out.append(indent).append("- ");
                TLGen_PageListItem item = list.items.get(i);
                if (item instanceof TLGen_PageListItem_pageListItemText text) {
                    if (!appendText(text.text, out)) {
                        return false;
                    }
                } else if (item instanceof TLGen_PageListItem_pageListItemBlocks nested) {
                    if (!appendNested(nested.blocks, out, indent + "  ")) {
                        return false;
                    }
                } else {
                    return false;
                }
            }
            return true;
        } else if (block instanceof TL_iv.pageBlockOrderedList list) {
            for (int i = 0; i < list.items.size(); i++) {
                if (i > 0) {
                    out.append('\n');
                }
                String marker = (i + 1) + ". ";
                out.append(indent).append(marker);
                TLGen_PageListOrderedItem item = list.items.get(i);
                if (item instanceof TLGen_PageListOrderedItem_pageListOrderedItemText text) {
                    if (!appendText(text.text, out)) {
                        return false;
                    }
                } else if (item instanceof TLGen_PageListOrderedItem_pageListOrderedItemBlocks nested) {
                    if (!appendNested(nested.blocks, out, indent + "   ")) {
                        return false;
                    }
                } else {
                    return false;
                }
            }
            return true;
        }
        return false;
    }

    private static boolean appendNested(ArrayList<TL_iv.PageBlock> blocks, StringBuilder out, String indent) {
        StringBuilder nested = new StringBuilder();
        if (!appendBlocks(blocks, nested, indent)) {
            return false;
        }
        String text = nested.toString();
        out.append(text.startsWith(indent) ? text.substring(indent.length()) : text);
        return true;
    }

    private static int headingLevel(TL_iv.PageBlock block) {
        if (block instanceof TL_iv.pageBlockHeading1) return 1;
        if (block instanceof TL_iv.pageBlockHeading2) return 2;
        if (block instanceof TL_iv.pageBlockHeading3) return 3;
        if (block instanceof TL_iv.pageBlockHeading4) return 4;
        if (block instanceof TL_iv.pageBlockHeading5) return 5;
        if (block instanceof TL_iv.pageBlockHeading6) return 6;
        return 0;
    }

    private static boolean appendText(TL_iv.RichText text, StringBuilder out) {
        if (text == null || text instanceof TL_iv.textEmpty) {
            return true;
        } else if (text instanceof TL_iv.textPlain plain) {
            if (plain.text != null) {
                out.append(plain.text.replace("\n", "  \n"));
            }
            return true;
        } else if (text instanceof TL_iv.textConcat concat) {
            for (int i = 0; i < concat.texts.size(); i++) {
                if (!appendText(concat.texts.get(i), out)) {
                    return false;
                }
            }
            return true;
        } else if (text instanceof TL_iv.textBold) {
            return wrap(text.text, out, "**", "**");
        } else if (text instanceof TL_iv.textItalic) {
            return wrap(text.text, out, "*", "*");
        } else if (text instanceof TL_iv.textStrike) {
            return wrap(text.text, out, "~~", "~~");
        } else if (text instanceof TL_iv.textFixed) {
            out.append('`');
            plain(text.text, out);
            out.append('`');
            return true;
        } else if (text instanceof TL_iv.textUrl url) {
            return wrap(text.text, out, "[", "](" + url.url + ")");
        } else if (text instanceof TL_iv.textUnderline || text instanceof TL_iv.textEmail || text instanceof TL_iv.textPhone
                || text instanceof TL_iv.textMention || text instanceof TL_iv.textHashtag) {
            return appendText(text.text, out);
        }
        return false;
    }

    private static boolean wrap(TL_iv.RichText text, StringBuilder out, String open, String close) {
        out.append(open);
        if (!appendText(text, out)) {
            return false;
        }
        out.append(close);
        return true;
    }

    private static void plain(TL_iv.RichText text, StringBuilder out) {
        if (text instanceof TL_iv.textPlain plain) {
            if (plain.text != null) {
                out.append(plain.text);
            }
        } else if (text instanceof TL_iv.textConcat concat) {
            for (int i = 0; i < concat.texts.size(); i++) {
                plain(concat.texts.get(i), out);
            }
        } else if (text != null && text.text != null) {
            plain(text.text, out);
        }
    }
}
