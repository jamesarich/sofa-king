import assert from 'node:assert/strict';
import { test } from 'node:test';
import { SkipTracker, upNextLine, type SkipLike } from './skips';

const COUNTDOWN = 5_000;
const intro = (auto = false): SkipLike => ({ kind: 'intro', endMs: 90_000, auto, runsToEnd: false });
const credits = (runsToEnd: boolean, auto = false): SkipLike => ({ kind: 'credits', endMs: 1_500_000, auto, runsToEnd });

test('outside a segment there is no button', () => {
    assert.deepEqual(new SkipTracker(COUNTDOWN).update(null, 0, true, false), { label: null, due: null });
});

test('with a button, Skip intro waits for a press, which seeks past the intro', () => {
    const tracker = new SkipTracker(COUNTDOWN);
    assert.deepEqual(tracker.update(intro(), 0, true, false), { label: 'Skip intro', due: null });
    assert.deepEqual(tracker.update(intro(), 60_000, true, false), { label: 'Skip intro', due: null });
    assert.deepEqual(tracker.press(false), { seekMs: 90_000 });
});

test('automatically, Skip intro counts down once playing and then skips, once', () => {
    const tracker = new SkipTracker(COUNTDOWN);
    assert.equal(tracker.update(intro(true), 0, false, false).label, 'Skip intro', 'no countdown while it buffers');
    assert.equal(tracker.update(intro(true), 1_000, true, false).label, 'Skip intro (5)');
    assert.equal(tracker.update(intro(true), 2_500, true, false).label, 'Skip intro (4)');
    assert.deepEqual(tracker.update(intro(true), 6_000, true, false), { label: 'Skip intro', due: { seekMs: 90_000 } });
    assert.deepEqual(tracker.update(intro(true), 6_250, true, false), { label: 'Skip intro', due: null });
});

test('any key stops the countdown and the button waits for a press', () => {
    const tracker = new SkipTracker(COUNTDOWN);
    tracker.update(intro(true), 0, true, false);
    tracker.stop();
    assert.deepEqual(tracker.update(intro(true), 10_000, true, false), { label: 'Skip intro', due: null });
});

test('credits that run to the end lead to the next episode; others skip to their end', () => {
    const tracker = new SkipTracker(COUNTDOWN);
    assert.equal(tracker.update(credits(true), 0, true, true).label, 'Next episode');
    assert.equal(tracker.press(true), 'next');
    assert.equal(tracker.update(credits(true), 0, true, false).label, 'Skip credits', 'no episode after this one');
    assert.deepEqual(tracker.press(false), { seekMs: 1_500_000 });
    assert.equal(tracker.update(credits(false), 0, true, true).label, 'Skip credits');
});

test('automatic credits before the next episode go on to it when the countdown runs out', () => {
    const tracker = new SkipTracker(COUNTDOWN);
    assert.equal(tracker.update(credits(true, true), 0, true, true).label, 'Next episode');
    assert.equal(tracker.update(credits(true, true), 5_000, true, true).due, 'next');
});

test('a new segment starts its own countdown', () => {
    const tracker = new SkipTracker(COUNTDOWN);
    tracker.update(intro(true), 0, true, false);
    tracker.stop();
    tracker.update(null, 100_000, true, false);
    assert.equal(tracker.update(credits(false, true), 200_000, true, false).label, 'Skip credits (5)');
});

test('the Up next line names the show and the episode', () => {
    assert.equal(upNextLine({ title: 'Two', showTitle: 'Show', episodeLabel: 'S1 E2' }), 'Show · S1 E2');
    assert.equal(upNextLine({ title: 'Two', showTitle: null, episodeLabel: 'S1 E2' }), 'S1 E2');
});
