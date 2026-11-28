import assert from 'node:assert/strict';
import { test } from 'node:test';
import { nextSpeed, speedLabel } from './speed';

test('Speed steps through 1×, 1.25×, 1.5× and 2× and back to normal', () => {
    assert.deepEqual([1, 1.25, 1.5, 2].map(nextSpeed), [1.25, 1.5, 2, 1]);
    assert.equal(nextSpeed(0.75), 1, 'a speed set elsewhere goes back to normal');
});

test('the button names the speed playing now', () => {
    assert.equal(speedLabel(1), 'Speed 1×');
    assert.equal(speedLabel(1.25), 'Speed 1.25×');
});
