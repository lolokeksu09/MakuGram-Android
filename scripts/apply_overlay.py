#!/usr/bin/env python3
"""Fail-closed patch for Telegram Android revision 7606ec2c...; no network."""
import hashlib, pathlib, shutil, subprocess, sys
BASE = '7606ec2c479e52973bb7f6bee76ce30dfa925370'
ROOT = pathlib.Path(__file__).resolve().parents[1]
JAVA = pathlib.Path('TMessagesProj/src/main/java/org/telegram')
ROW = '        items.add(SettingCell.Factory.of(1, IconBackgroundColors.BLUE.top, IconBackgroundColors.BLUE.bottom, R.drawable.settings_account, getString(R.string.SettingsAccount), getString(R.string.SettingsAccountInfo)));'
SWITCH = '        switch (item.id) {\n            case 1:\n                presentSettingFragment(new UserInfoActivity());'
PHONE = '        if (user != null) {\n            sb.append(PhoneFormat.getInstance().format("+" + user.phone));\n        }\n        final String username = UserObject.getPublicUsername(user);'

def once(text, old, new):
    if text.count(old) != 1:
        raise ValueError('Expected exactly one source anchor: ' + old[:100])
    return text.replace(old, new, 1)

def patch_settings(text):
    if 'case 19001:' in text or 'SettingCell.Factory.of(19001,' in text:
        raise ValueError('MakuGram row ID already in use')
    text = once(text, ROW, '        items.add(SettingCell.Factory.of(19001, IconBackgroundColors.GREEN.top, IconBackgroundColors.GREEN.bottom, R.drawable.settings_features,\n            "MakuGram", LocaleController.getInstance().getCurrentLocale().getLanguage().equals("ru") ? "Функции MakuGram" : "MakuGram Features"));\n' + ROW)
    text = once(text, SWITCH, '        switch (item.id) {\n            case 19001:\n                org.telegram.makugram.MakuSettingsActivity maku = new org.telegram.makugram.MakuSettingsActivity(getCurrentAccount(), getUserConfig().getClientUserId(), this::setInfo);\n                presentSettingFragment(maku);\n                break;\n            case 1:\n                presentSettingFragment(new UserInfoActivity());')
    text = once(text, PHONE, '        if (user != null && !org.telegram.makugram.MakuSettings.hidePhoneInSettings(ApplicationLoader.applicationContext, user.id)) {\n            sb.append(PhoneFormat.getInstance().format("+" + user.phone));\n        }\n        final String username = UserObject.getPublicUsername(user);')
    return once(text, '            sb.append(" • @").append(username);', '            if (sb.length() > 0) sb.append(" • ");\n            sb.append("@").append(username);')

PROFILE_DECL = "    private final static int copy_link_profile = 42;"
PROFILE_MENU = "        if (imageUpdater != null) {\n            otherItem.addSubItem(set_as_main, R.drawable.msg_openprofile, LocaleController.getString(R.string.SetAsMain));"
PROFILE_CLICK = "                } else if (id == copy_link_profile) {"
PROFILE_BLOB = '0211b26bcabe4cae63ff00aed806d636e125eeff'

def patch_profile(text):
    if 'maku_copy_peer_id' in text or '19002' in text:
        raise ValueError('MakuGram profile menu ID already in use')
    text = once(text, PROFILE_DECL, PROFILE_DECL + "\n    private final static int maku_copy_peer_id = 19002;")
    text = once(text, PROFILE_MENU, "        if ((userId > 0 || chatId > 0) && org.telegram.makugram.MakuSettings.showProfileDetails(context, getUserConfig().getClientUserId())) {\n            long peerId = userId > 0 ? userId : -chatId;\n            otherItem.addSubItem(maku_copy_peer_id, R.drawable.msg_copy,\n                (LocaleController.getInstance().getCurrentLocale().getLanguage().equals(\"ru\") ? \"Копировать ID: \" : \"Copy ID: \") + peerId);\n        }\n\n" + PROFILE_MENU)
    return once(text, PROFILE_CLICK, "                } else if (id == maku_copy_peer_id) {\n                    long peerId = userId > 0 ? userId : -chatId;\n                    if (peerId != 0) {\n                        AndroidUtilities.addToClipboard(Long.toString(peerId));\n                    }\n" + PROFILE_CLICK)


SEARCH_BLOB = '46ea8f0048d84ad099d858d6435ba6664bd40c9c'
SEARCH_REPLACEMENTS = [
    ("    private final ArrayList<MessageObject> searchResultMessages = new ArrayList<>();", "    private final org.telegram.makugram.SearchProjection<MessageObject> makuSearchProjection = new org.telegram.makugram.SearchProjection<>();\n    private final java.util.List<MessageObject> searchResultMessages = makuSearchProjection.raw();\n    private final java.util.List<MessageObject> makuVisibleMessages = makuSearchProjection.visible();\n    private org.telegram.makugram.SpamFilter makuSearchFilter;\n    private java.util.Set<Long> makuHiddenDialogs = java.util.Collections.emptySet();\n    private boolean makuHiddenOnly() {\n        return !searchResultMessages.isEmpty() && makuVisibleMessages.isEmpty();\n    }"),
    ("    public final static int VIEW_TYPE_EMPTY_RESULT = 10;", "    public final static int VIEW_TYPE_EMPTY_RESULT = 10;\n    private static final int VIEW_TYPE_MAKU_HIDDEN = 19003;"),
    ("    public void loadMoreSearchMessages() {\n        if (reqForumId != 0 && reqId != 0) {", "    public void loadMoreSearchMessages() {\n        if (makuHiddenOnly() || reqId != 0 || reqForumId != 0) {\n            return;\n        }\n        if (reqForumId != 0 && reqId != 0) {"),
    ("                        if (req.offset_id == 0) {\n                            searchResultMessages.clear();\n                        }", "                        if (req.offset_id == 0) {\n                            makuSearchProjection.clear();\n                            makuSearchFilter = org.telegram.makugram.MakuSettings.searchFilter(mContext, UserConfig.getInstance(currentAccount).getClientUserId());\n                            makuHiddenDialogs = org.telegram.makugram.MakuSettings.hiddenDialogs(mContext, UserConfig.getInstance(currentAccount).getClientUserId());\n                        }"),
    ("                            searchResultMessages.add(msg);", "                            makuSearchProjection.add(msg, value -> !makuHiddenDialogs.contains(value.getDialogId()) && (makuSearchFilter == null || !makuSearchFilter.matches(value.messageOwner.message)));"),
    ("        int messagesCount = searchResultMessages.size();\n        if ((currentMessagesFilter != Filter.All || forceLoadingMessages) && searchResultMessages.isEmpty()) {\n            messagesCount = forceLoadingMessages ? 3 : 1;\n        }", "        int messagesCount = makuVisibleMessages.size();\n        if (makuHiddenOnly()) {\n            messagesCount = 1;\n        } else if ((currentMessagesFilter != Filter.All || forceLoadingMessages) && makuVisibleMessages.isEmpty()) {\n            messagesCount = forceLoadingMessages ? 3 : 1;\n        }"),
    ("            count += 1 + messagesCount + (messagesSearchEndReached ? 0 : 1);", "            count += 1 + messagesCount + (messagesSearchEndReached || makuHiddenOnly() ? 0 : 1);"),
    ("            case VIEW_TYPE_EMPTY_RESULT:\n                view = messagesEmptyLayout", "            case VIEW_TYPE_MAKU_HIDDEN:\n                TextView hidden = new TextView(mContext);\n                hidden.setGravity(Gravity.CENTER);\n                hidden.setPadding(dp(20), dp(16), dp(20), dp(16));\n                hidden.setMinHeight(dp(64));\n                hidden.setTextSize(15);\n                ThemeBind.textColor(hidden, Theme.key_windowBackgroundWhiteBlackText, resourcesProvider);\n                view = hidden;\n                break;\n            case VIEW_TYPE_EMPTY_RESULT:\n                view = messagesEmptyLayout"),
    ("    public void onBindViewHolder(RecyclerView.ViewHolder holder, int position) {\n        switch (holder.getItemViewType()) {", "    public void onBindViewHolder(RecyclerView.ViewHolder holder, int position) {\n        switch (holder.getItemViewType()) {\n            case VIEW_TYPE_MAKU_HIDDEN: {\n                TextView hidden = (TextView) holder.itemView;\n                boolean ru = \"ru\".equals(LocaleController.getInstance().getCurrentLocale().getLanguage());\n                hidden.setText(messagesSearchEndReached\n                    ? (ru ? \"Все найденные сообщения скрыты фильтром MakuGram\" : \"All results hidden by MakuGram\")\n                    : (ru ? \"Сообщения скрыты фильтром · Искать дальше\" : \"Results hidden by filter · Search further\"));\n                hidden.setOnClickListener(messagesSearchEndReached ? null : v -> {\n                    if (makuHiddenOnly() && !messagesSearchEndReached && reqId == 0 && lastMessagesSearchId == lastSearchId) {\n                        searchMessagesInternal(lastMessagesSearchString, lastMessagesSearchId);\n                    }\n                });\n                break;\n            }"),
    ("        if (i >= 0 && i < messagesCount) {\n            if (i == 0) {\n                return VIEW_TYPE_GRAY_SECTION;\n            } else if (forceLoadingMessages && searchResultMessages.isEmpty()) {", "        if (i >= 0 && i < messagesCount) {\n            if (i == 0) {\n                return VIEW_TYPE_GRAY_SECTION;\n            } else if (makuHiddenOnly()) {\n                return VIEW_TYPE_MAKU_HIDDEN;\n            } else if (forceLoadingMessages && searchResultMessages.isEmpty()) {"),
]
SEARCH_UI_START = "    public int getItemCount() {\n        if (waitingResponseCount == 3)"

def patch_search(text):
    if 'VIEW_TYPE_MAKU_HIDDEN' in text:
        raise ValueError('Search overlay already applied')
    for old, new in SEARCH_REPLACEMENTS:
        text = once(text, old, new)
    if text.count('searchResultMessages.clear()') != 7:
        raise ValueError('Unexpected search reset count')
    text = text.replace('searchResultMessages.clear()', 'makuSearchProjection.clear()')
    if text.count(SEARCH_UI_START) != 1:
        raise ValueError('Unexpected search UI entry')
    before, after = text.split(SEARCH_UI_START, 1)
    after = after.replace('searchResultMessages', 'makuVisibleMessages')
    old = 'int messagesCount = makuVisibleMessages.isEmpty() ? 0 : makuVisibleMessages.size() + 1;'
    if after.count(old) != 4:
        raise ValueError('Unexpected display count anchors')
    after = after.replace(old, 'int messagesCount = makuHiddenOnly() ? 2 : (makuVisibleMessages.isEmpty() ? 0 : makuVisibleMessages.size() + 1);')
    after = after.replace('if ((currentMessagesFilter != Filter.All || forceLoadingMessages) && makuVisibleMessages.isEmpty())', 'if (!makuHiddenOnly() && (currentMessagesFilter != Filter.All || forceLoadingMessages) && makuVisibleMessages.isEmpty())')
    return before + SEARCH_UI_START + after


def main():
    if len(sys.argv) != 2: raise SystemExit('Usage: apply_overlay.py CHECKOUT')
    checkout = pathlib.Path(sys.argv[1]).resolve()
    head = subprocess.check_output(['git', '-C', str(checkout), 'rev-parse', 'HEAD'], text=True).strip()
    if head != BASE: raise SystemExit('Unsupported upstream revision: ' + head)
    path = checkout / JAVA / 'ui/SettingsActivity.java'
    dest = checkout / JAVA / 'makugram'
    if dest.exists(): raise SystemExit('Overlay already exists; use a new clean checkout')
    raw = path.read_bytes()
    blob = hashlib.sha1(f'blob {len(raw)}\0'.encode('ascii') + raw).hexdigest()
    if blob != '58639adf6146a6918c05a362f6baeb18bd579944':
        raise SystemExit('SettingsActivity.java differs from inspected upstream blob; refusing patch')
    source = raw.decode('utf-8')
    patched = patch_settings(source)
    profile = checkout / JAVA / 'ui/ProfileActivity.java'
    profile_raw = profile.read_bytes()
    profile_blob = hashlib.sha1(f'blob {len(profile_raw)}\0'.encode('ascii') + profile_raw).hexdigest()
    if profile_blob != PROFILE_BLOB:
        raise SystemExit('ProfileActivity.java differs from inspected upstream blob; refusing patch')
    profile_patched = patch_profile(profile_raw.decode('utf-8'))
    search = checkout / JAVA / 'ui/Adapters/DialogsSearchAdapter.java'
    search_raw = search.read_bytes()
    search_blob = hashlib.sha1(f'blob {len(search_raw)}\0'.encode('ascii') + search_raw).hexdigest()
    if search_blob != SEARCH_BLOB:
        raise SystemExit('DialogsSearchAdapter.java differs from inspected upstream blob; refusing patch')
    search_patched = patch_search(search_raw.decode('utf-8'))
    shutil.copytree(ROOT / 'src/org/telegram/makugram', dest)
    search.write_text(search_patched, encoding='utf-8')
    profile.write_text(profile_patched, encoding='utf-8')
    path.write_text(patched, encoding='utf-8')
    print('Applied MakuGram settings row, account-scoped settings and settings header phone hiding, and copy peer ID in profile menu')

if __name__ == '__main__': main()
