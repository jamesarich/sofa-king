// The library player's Skip intro and Skip credits button: core says which segment the picture is in and how the
// settings meet it, and this keeps the countdown an automatic skip runs before it skips.

/** What the player needs of core's `WebSkip`. */
export interface SkipLike {
    kind: string;
    endMs: number;
    auto: boolean;
    runsToEnd: boolean;
}

/** What a skip does: seek to a place in the item, or go on to what plays next. */
export type SkipAction = { seekMs: number } | 'next' | null;

export interface SkipView {
    /** The button's label; null hides it. */
    label: string | null;
    /** What to do now, once an automatic skip's countdown has run out. */
    due: SkipAction;
}

const NO_SKIP: SkipView = { label: null, due: null };

export class SkipTracker {
    private skip: SkipLike | null = null;
    private key: string | null = null;
    /** When the countdown started, on the clock [update] is given; null before it starts or once stopped. */
    private startedAt: number | null = null;
    /** The viewer stopped this segment's countdown, or it ran out: the button stays and waits for a press. */
    private stopped = false;

    constructor(private readonly countdownMs: number) {}

    /**
     * The button for [skip], the segment the picture is in now (null outside one), at [nowMs] on a steady clock.
     * The countdown starts only while [playing], so a start inside the intro does not run out while it buffers;
     * [hasNext] says there is an episode after this one, which credits that run to the end lead to.
     */
    update(skip: SkipLike | null, nowMs: number, playing: boolean, hasNext: boolean): SkipView {
        const key = skip ? `${skip.kind}:${skip.endMs}` : null;
        if (key !== this.key) {
            this.key = key;
            this.startedAt = null;
            this.stopped = false;
        }
        this.skip = skip;
        if (!skip) return NO_SKIP;
        const toNext = skip.runsToEnd && hasNext;
        const plain = toNext ? 'Next episode' : skip.kind === 'credits' ? 'Skip credits' : 'Skip intro';
        if (!skip.auto || this.stopped) return { label: plain, due: null };
        if (this.startedAt === null) {
            if (!playing) return { label: plain, due: null };
            this.startedAt = nowMs;
        }
        const left = this.countdownMs - (nowMs - this.startedAt);
        if (left <= 0) {
            this.stopped = true;
            return { label: plain, due: this.action(hasNext) };
        }
        return { label: toNext ? plain : `${plain} (${Math.ceil(left / 1000)})`, due: null };
    }

    /** The viewer pressed the button: what it does for the segment [update] saw last. */
    press(hasNext: boolean): SkipAction {
        this.stopped = true;
        return this.action(hasNext);
    }

    /** Any key stops the countdown; the button stays for a press. */
    stop(): void {
        if (this.skip?.auto) this.stopped = true;
    }

    private action(hasNext: boolean): SkipAction {
        if (!this.skip) return null;
        return this.skip.runsToEnd && hasNext ? 'next' : { seekMs: this.skip.endMs };
    }
}

/** What the Up next card needs of the episode after this one. */
export interface NextLike {
    title: string;
    showTitle?: string | null;
    episodeLabel?: string | null;
}

/** The line under the next episode's title: its show and number, as the apps' Up next card shows them. */
export function upNextLine(next: NextLike): string {
    return [next.showTitle, next.episodeLabel].filter((part): part is string => !!part).join(' · ');
}

/** How long the Up next card counts down before it plays the next episode, as the apps' card does. */
export const UP_NEXT_SECONDS = 10;
