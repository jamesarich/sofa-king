// The library player's music queue: what its buttons say and where the end of a song goes.

/** What the player needs of core's `WebQueue`. */
export interface QueueLike {
    songs: ArrayLike<{ id: string }>;
    position: number;
}

/** The Repeat button's label for core's `OFF`, `ALL` or `ONE`. */
export function repeatLabel(repeat: string): string {
    return repeat === 'ALL' ? 'Repeat all' : repeat === 'ONE' ? 'Repeat one' : 'Repeat off';
}

/**
 * Where the player goes once [moved], the queue after a step, is known: `again` plays the song [playingId] once more
 * in place, `leave` ends the queue (it played out), else the id of the song to open.
 */
export function queueStep(moved: QueueLike | null | undefined, playingId: string): 'again' | 'leave' | string {
    if (!moved) return 'leave';
    const id = moved.songs[moved.position]?.id;
    if (id === undefined) return 'leave';
    return id === playingId ? 'again' : id;
}
