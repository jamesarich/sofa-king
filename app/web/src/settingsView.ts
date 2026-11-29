import type { WebSettingsState } from '@sofaking/core';
import { button, h } from './dom';
import { isSignedOut } from './messages';
import { pairingMessage } from './pairing';
import { signedOutNotice } from './signedOut';
import { Watches, type Context, type View } from './view';

const BREAK_CHOICES: Array<[string, string]> = [
    ['PLAY', 'Play the ads'],
    ['SCREEN_MUTED', 'Cover and mute them'],
    ['SCREEN', 'Cover them'],
];

const SKIP_CHOICES: Array<[string, string]> = [
    ['AUTO', 'Automatically'],
    ['BUTTON', 'With a button'],
    ['OFF', 'Off'],
];

/** What the app says about the pairing it tried on opening, until Settings shows it. */
let pairingNote = '';

export function noteFromPairing(message: string): void {
    pairingNote = message;
}

/** Settings: the server (address, a pairing code or a token), the ad breaks, captions, skipping intros and credits, autoplay. */
export function settingsView(ctx: Context): View {
    const watches = new Watches();
    const url = h('input', { attrs: { type: 'url', id: 'server-url', placeholder: 'http://192.168.1.10:9193', autocomplete: 'off' } });
    const token = h('input', { attrs: { type: 'password', id: 'server-token', autocomplete: 'off' } });
    const code = h('input', { attrs: { type: 'text', id: 'pair-code', inputmode: 'numeric', maxlength: 6, placeholder: '123456', autocomplete: 'off' } });
    const message = h('p', { class: 'status', text: pairingNote, attrs: { role: 'status' } });
    const breaks = h('select', { attrs: { id: 'breaks' } }, ...BREAK_CHOICES.map(([value, label]) => h('option', { text: label, attrs: { value } })));
    const captions = h('input', { attrs: { type: 'checkbox', id: 'captions' } });
    const skipSelect = (id: string) => h('select', { attrs: { id } }, ...SKIP_CHOICES.map(([value, label]) => h('option', { text: label, attrs: { value } })));
    const skipIntros = skipSelect('skip-intros');
    const skipCredits = skipSelect('skip-credits');
    const autoplay = h('input', { attrs: { type: 'checkbox', id: 'autoplay-next' } });
    const tokenNote = h('span', { class: 'hint' });
    const signedOut = signedOutNotice(false);
    signedOut.hidden = true;
    let current: WebSettingsState | null = null;
    let filled = false;

    const pair = async () => {
        const server = url.value.trim() || current?.serverUrl || window.location.origin;
        message.textContent = 'Pairing';
        const failure = await ctx.core.settings.pair(server, code.value);
        message.textContent = failure ? pairingMessage(failure) : 'Paired.';
        if (!failure) code.value = '';
    };
    const save = () => {
        ctx.core.settings.saveServer(url.value.trim(), token.value === '' && current?.tokenSet ? null : token.value);
        token.value = '';
        message.textContent = 'Saved.';
    };

    breaks.addEventListener('change', () => ctx.core.settings.setLiveBreaks(breaks.value));
    captions.addEventListener('change', () => ctx.core.settings.setCaptions(captions.checked));
    skipIntros.addEventListener('change', () => ctx.core.settings.setSkip('INTROS', skipIntros.value));
    skipCredits.addEventListener('change', () => ctx.core.settings.setSkip('CREDITS', skipCredits.value));
    autoplay.addEventListener('change', () => ctx.core.settings.setAutoplayNext(autoplay.checked));

    watches.add(ctx.core.guide.watchSettings((settings) => {
        current = settings;
        // The address is the viewer's to type in; it fills once from what is saved.
        if (!filled) {
            filled = true;
            url.value = settings.serverUrl;
        }
        tokenNote.textContent = settings.tokenSet ? 'A token is saved; leave this empty to keep it.' : 'Leave empty for a server without one.';
        breaks.value = settings.liveBreaks;
        captions.checked = settings.captionsEnabled;
        skipIntros.value = settings.skipIntros;
        skipCredits.value = settings.skipCredits;
        autoplay.checked = settings.autoplayNext;
    }));

    watches.add(ctx.core.guide.watchLineup((lineup) => {
        const out = isSignedOut(lineup);
        if (out && signedOut.hidden) code.focus();
        signedOut.hidden = !out;
    }));

    const el = h(
        'section',
        { class: 'settings' },
        h('h1', { text: 'Settings' }),
        signedOut,
        h(
            'fieldset',
            {},
            h('legend', { text: 'Server' }),
            h('label', { attrs: { for: 'server-url' }, text: 'Address' }),
            url,
            h('label', { attrs: { for: 'server-token' }, text: 'API token' }),
            token,
            tokenNote,
            button('Save', save),
            h('label', { attrs: { for: 'pair-code' }, text: 'Pairing code from the portal' }),
            code,
            button('Pair', () => void pair()),
            message,
        ),
        h(
            'fieldset',
            {},
            h('legend', { text: 'Live TV' }),
            h('label', { attrs: { for: 'breaks' }, text: 'During ads' }),
            breaks,
            h('label', { class: 'check' }, captions, ' Captions'),
        ),
        h(
            'fieldset',
            {},
            h('legend', { text: 'Library' }),
            h('label', { attrs: { for: 'skip-intros' }, text: 'Skip intros' }),
            skipIntros,
            h('label', { attrs: { for: 'skip-credits' }, text: 'Skip credits' }),
            skipCredits,
            h('span', { class: 'hint', text: 'Automatically counts down 5 seconds and then skips; any key stops it. Credits that end an episode lead to the next one.' }),
            h('label', { class: 'check' }, autoplay, ' Autoplay next episode'),
            h('span', { class: 'hint', text: 'When an episode ends, Up next counts down 10 seconds and plays the next one. Off, it waits for Play now.' }),
        ),
    );
    pairingNote = '';
    return { el, dispose: () => watches.cancel() };
}
