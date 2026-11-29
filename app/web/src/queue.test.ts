import assert from 'node:assert/strict';
import { test } from 'node:test';
import { queueStep, repeatLabel } from './queue';

const songs = [{ id: 's1' }, { id: 's2' }];

test('the end of a song opens the next one, plays it again on Repeat one, and leaves when the queue played out', () => {
    assert.equal(queueStep({ songs, position: 1 }, 's1'), 's2');
    assert.equal(queueStep({ songs, position: 0 }, 's1'), 'again');
    assert.equal(queueStep(null, 's2'), 'leave');
});

test('Repeat names what it does', () => {
    assert.deepEqual(['OFF', 'ALL', 'ONE'].map(repeatLabel), ['Repeat off', 'Repeat all', 'Repeat one']);
});
