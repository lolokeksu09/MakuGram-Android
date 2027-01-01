/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.ventrygram;

import android.os.Bundle;
import android.text.TextUtils;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import org.telegram.messenger.*;
import org.telegram.tlgen.*;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.Components.AlertsCreator;
import org.telegram.ui.DialogsActivity;

/** Explicit consent for direct forwarding. Single-chat drafts keep Telegram's own send button. */
public final class SelectionForward {
    private SelectionForward() {}

    // Called after appending the current message. Finish early if the next complete
    // album would otherwise straddle two messages.forwardMessages requests.
    public static boolean closeBeforeAlbum(List<MessageObject> list, int index, int used) {
        if (list.size() <= 100 || used <= 90 || used >= 100 || index + 1 >= list.size()) return false;
        MessageObject here = list.get(index), next = list.get(index + 1);
        long group = next.getGroupId(), did = next.getDialogId();
        if (group == 0 || here.getGroupId() == group || here.getDialogId() != did) return false;
        for (int i = index + 1; i < list.size(); i++) {
            MessageObject item = list.get(i);
            if (item.getGroupId() != group || item.getDialogId() != did) break;
            if (++used > 100) return true;
        }
        return false;
    }

    /** The combined photo/video tab can be paged from either end. Neither the
     * boundary of an unloaded page nor a filtered tab proves album membership. */
    public static boolean wholeAlbums(List<MessageObject> chosen, List<MessageObject> loaded,
            boolean combined, boolean startReached, boolean endReached) {
        HashMap<Long, HashSet<MessageObject>> groups = new HashMap<>();
        long previous = 0;
        for (MessageObject item : chosen) {
            long id = item.getGroupId();
            if (id != 0) {
                if (!combined || !VentrySettings.ordinaryViewerMedia(item)) return false;
                if (previous != id && groups.containsKey(id)) return false;
                if (!groups.computeIfAbsent(id, k -> new HashSet<>()).add(item)) return false;
            }
            previous = id;
        }
        if (groups.isEmpty()) return true;
        for (HashSet<MessageObject> group : groups.values())
            if (group.size() < 2 || group.size() > 10) return false;
        if (loaded == null || loaded.isEmpty()) return false;
        long source = chosen.get(0).getDialogId();
        for (int i = 0; i < loaded.size(); i++) {
            MessageObject member = loaded.get(i);
            if (member == null || member.getDialogId() != source) continue;
            HashSet<MessageObject> group = groups.get(member.getGroupId());
            if (group != null && ((i == 0 && !startReached) || (i == loaded.size()-1 && !endReached)
                    || !group.remove(member))) return false;
        }
        for (HashSet<MessageObject> group : groups.values()) if (!group.isEmpty()) return false;
        return true;
    }

    private static boolean ru() {
        return "ru".equals(LocaleController.getInstance().getCurrentLocale().getLanguage());
    }

    private static void warn(DialogsActivity picker) {
        if (picker.getParentActivity() != null)
            Toast.makeText(picker.getParentActivity(), ru() ?
                    "Проверьте выделение и права получателей. Выберите обычные чаты без тем и повтора отправки." :
                    "Check your selection and permissions. Choose ordinary chats without topics or repeated scheduling.",
                    Toast.LENGTH_LONG).show();
    }

    private static long price(MessagesController controller, long did) {
        long value = controller.getSendPaidMessagesStars(did);
        if (value <= 0 && did > 0) value = DialogObject.getMessagesStarsPrice(controller.isUserContactBlocked(did));
        return value;
    }

    private static boolean targets(DialogsActivity picker, ArrayList<Long> recipients,
            List<MessageObject> messages, boolean comment, HashMap<Long,Long> prices) {
        MessagesController controller = picker.getMessagesController();
        if (recipients.isEmpty() || controller.isFrozen()) return false;
        for (long did : recipients) {
            if (did == 0 || DialogObject.isEncryptedDialog(did) || controller.isMonoForum(did)
                    || VentryDialogs.isSecret(picker.getCurrentAccount(),did)) return false;
            if (did < 0) {
                TLGen_Chat chat = controller.getChat(-did);
                if (chat == null || ChatObject.isForum(chat) || ChatObject.isNotInChat(chat)
                        || !ChatObject.canWriteToChat(chat) || (comment && !ChatObject.canSendPlain(chat))
                        || (chat.slowmode_enabled && !ChatObject.hasAdminRights(chat)
                            && (messages.size() > 1 || comment))) return false;
                for (MessageObject item : messages) {
                    if ((item.type == MessageObject.TYPE_TEXT && !ChatObject.canSendPlain(chat))
                            || SendMessagesHelper.canSendMessageToChat(chat,item) != 0) return false;
                }
            } else {
                TLGen_User user = controller.getUser(did);
                if (user == null || UserObject.isDeleted(user)) return false;
                TLGen_UserFull full = controller.getUserFull(did);
                if (full != null && full.voice_messages_forbidden) {
                    for (MessageObject item : messages)
                        if (item.isVoice() || item.isRoundVideo()) return false;
                }
            }
            Bundle args = new Bundle();
            args.putLong(did > 0 ? "user_id" : "chat_id",Math.abs(did));
            if (!controller.checkCanOpenChat(args,picker)) return false;
            if (prices != null && !Objects.equals(prices.get(did),price(controller,did))) return false;
        }
        return true;
    }

    // Always let the picker retain its delegate until the final confirmation.
    // Cancelling either this alert or Telegram's Stars prompt leaves selection intact.
    public static boolean confirm(DialogsActivity picker, List<MessagesStorage.TopicKey> keys, long owner,
            List<MessageObject> batch, boolean withoutAuthor, CharSequence note, boolean notify, int date, int repeat,
            BooleanSupplier current, Runnable completed) {
        int account = picker.getCurrentAccount();
        ArrayList<MessageObject> messages = new ArrayList<>(batch);
        ArrayList<Long> recipients = new ArrayList<>();
        HashSet<Long> distinct = new HashSet<>();
        if (keys == null || messages.isEmpty() || messages.size() > 1000 || repeat != 0 || !current.getAsBoolean()) {
            warn(picker);
            return false;
        }
        for (MessagesStorage.TopicKey key : keys) {
            if (key == null || key.topicId != 0 || !distinct.add(key.dialogId)) { warn(picker); return false; }
            recipients.add(key.dialogId);
        }
        final String comment = TextUtils.isEmpty(note) ? null : note.toString();
        final int count = messages.size() + (comment == null ? 0 : 1);
        final int[] ids = new int[messages.size()], edits = new int[messages.size()];
        final long[] groups = new long[messages.size()];
        for (int i=0; i<messages.size(); i++) {
            MessageObject item = messages.get(i);
            if (item == null || item.messageOwner == null) return false;
            ids[i] = item.getId();
            edits[i] = item.messageOwner.edit_date;
            groups[i] = item.getGroupId();
        }
        BooleanSupplier valid = () -> {
            if (account != UserConfig.selectedAccount || account != picker.getCurrentAccount() || owner <= 0
                    || picker.getUserConfig().getClientUserId() != owner || picker.getParentActivity() == null
                    || picker.isPaused() || !picker.isLastFragment() || !current.getAsBoolean()) return false;
            for (int i=0; i<messages.size(); i++) {
                MessageObject item = messages.get(i);
                if (item.deleted || item.currentAccount != account || item.messageOwner == null || !item.canForwardMessage()
                        || item.getId() != ids[i] || item.messageOwner.edit_date != edits[i] || item.getGroupId() != groups[i]
                        || item.messageOwner.noforwards || item.isEditing() || item.isSending()) return false;
            }
            return true;
        };
        if (!valid.getAsBoolean() || !targets(picker,recipients,messages,comment!=null,null)) {
            warn(picker);
            return false;
        }
        boolean russian = ru();
        StringBuilder text = new StringBuilder(russian ? "Сообщений на чат: " : "Messages per chat: ").append(count)
                .append(russian ? "\nЧатов: " : "\nChats: ").append(recipients.size());
        final HashMap<Long,Long> preview = new HashMap<>();
        long cost = 0;
        for (long did : recipients) {
            long unit = price(picker.getMessagesController(),did);
            // Telegram's Stars alert formats a signed 32-bit total.
            if (unit < 0 || unit > (Integer.MAX_VALUE - cost) / count) { warn(picker); return false; }
            preview.put(did,unit);
            cost += count * unit;
            if (!VentrySettings.streamerForAccount(picker.getParentActivity(),account)) {
                text.append("\n• ").append(DialogObject.getName(account,did));
            }
        }
        if (cost > 0) text.append(russian ? "\nВсего звёзд: " : "\nTotal Stars: ").append(cost);
        if (comment != null) text.append(russian ? "\nКомментарий: " : "\nComment: ").append(comment);
        if (!notify) text.append(russian ? "\nБез звука" : "\nSilent");
        if (date != 0) text.append(russian ? "\nЗапланировано: " : "\nScheduled: ")
                .append(date == 0x7ffffffe ? (russian ? "при появлении в сети" : "when online") :
                        java.text.DateFormat.getDateTimeInstance().format(new java.util.Date(date * 1000L)));
        AtomicBoolean clicked = new AtomicBoolean(), dispatched = new AtomicBoolean();
        picker.showDialog(new AlertDialog.Builder(picker.getParentActivity(),picker.getResourceProvider())
                .setTitle(withoutAuthor ? (russian ? "Переслать без автора?" : "Forward without author?") :
                        (russian ? "Переслать сообщения?" : "Forward messages?"))
                .setMessage(text)
                .setNegativeButton(LocaleController.getString(R.string.Cancel),null)
                .setPositiveButton(LocaleController.getString(R.string.Send),(dialog,which) -> {
                    if (!clicked.compareAndSet(false,true)) return;
                    AndroidUtilities.runOnUIThread(() -> {
                        if (!valid.getAsBoolean() || !targets(picker,recipients,messages,comment!=null,preview)) {
                            warn(picker);
                            return;
                        }
                        AlertsCreator.ensurePaidMessagesMultiConfirmation(account,recipients,count,prices -> {
                            if (!dispatched.compareAndSet(false,true)) return;
                            if (!valid.getAsBoolean() || !preview.equals(prices)
                                    || !targets(picker,recipients,messages,comment!=null,prices)) {
                                warn(picker);
                                return;
                            }
                            picker.setDelegate(null);
                            SendMessagesHelper sender = picker.getSendMessagesHelper();
                            for (long did : recipients) {
                                long price = prices.get(did);
                                if (comment != null) {
                                    SendMessagesHelper.SendMessageParams params = SendMessagesHelper.SendMessageParams.of(
                                            comment,did,null,null,null,true,null,null,null,notify,date,0,null,false);
                                    params.payStars = price;
                                    sender.sendMessage(params);
                                }
                                sender.sendMessage(messages,did,withoutAuthor,false,notify,date,price);
                            }
                            completed.run();
                            picker.finishFragment();
                        });
                    });
                }).create());
        return false;
    }
}
