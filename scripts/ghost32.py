# SPDX-License-Identifier: GPL-3.0-only
"""Layer peer protections over the existing Ghost guards, never relax a global rule."""
from features120 import JAVA, once

PREFIX = 'org.telegram.ventrygram.'
PEERS = PREFIX + 'VentryGhostPeers.'
READ = PREFIX + 'Port120.ghost(currentAccount, "ghostMarkRead")'
ACTIVITY = PREFIX + 'Port120.ghost(currentAccount, "hideActivity")'
STORIES = PREFIX + 'Port120.ghost(currentAccount, "ghostHideStoriesView")'


def add(source, guard, method, peer, tail='', count=1, slot='currentAccount'):
    extra = f'{PEERS}{method}({slot}, {peer})'
    if extra in source or source.count(guard + tail) != count:
        raise ValueError(f'Unexpected Ghost guard for {method} at {peer}')
    return source.replace(guard + tail, f'({guard} || {extra})' + tail)


def messages(source):
    for peer, count in (('did', 2), ('dialogId', 3), ('messageObject.getDialogId()', 1)):
        source = add(source, READ, 'read', peer, f' && !DialogObject.isEncryptedDialog({peer})', count)
    for peer in ('task.dialogId', 'dialogId'):
        guard = f'{PREFIX}VentryGhost.blockRead(currentAccount, {peer})'
        source = once(source, guard, f'({guard} || {PEERS}read(currentAccount, {peer}))')
    return add(source, ACTIVITY, 'activity', 'dialogId')


def stories(source):
    # markStoryAsRead computes the peer only after rejecting null story objects.
    mark = '    public boolean markStoryAsRead(TLGen_PeerStories userStories, TL_stories.StoryItem storyItem, boolean profile) {'
    anchor = mark + f'''
            if ({STORIES}) return false;
        if (storyItem == null || userStories == null) {{
            return false;
        }}
        final long dialogId = DialogObject.getPeerDialogId(userStories.peer);'''
    source = once(source, anchor, anchor + f'\n        if ({PEERS}story(currentAccount, dialogId)) return false;')
    seen = f'            if (seenStories.contains(storyId)) return false;\n            if ({STORIES}) return false;'
    return once(source, seen, seen + f'\n            if ({PEERS}story(currentAccount, dialogId)) return false;')


def apply(root):
    for name, patch in (
        ('messenger/MessagesController', messages),
        ('ui/Stories/StoriesController', stories),
        ('messenger/LocationController', lambda s: add(s, READ, 'read', 'dialogId')),
        ('ui/LocationActivity', lambda s: add(s, READ.replace('currentAccount', 'makuSlot'), 'read', 'dialog_id',
                                              count=2, slot='makuSlot')),
        ('ui/EmojiAnimationsOverlay', lambda s: add(s, ACTIVITY, 'activity', 'dialogId')),
    ):
        path = root / JAVA / (name + '.java')
        path.write_text(patch(path.read_text(encoding='utf-8')), encoding='utf-8')
