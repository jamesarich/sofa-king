// The library player's Speed button, which steps through the speeds the apps' Speed does.

/** The speeds Speed steps through and back to the first, as the apps' library player does. */
export const PLAYBACK_SPEEDS = [1, 1.25, 1.5, 2];

/** The speed after [speed]; one not in [PLAYBACK_SPEEDS] goes back to normal. */
export function nextSpeed(speed: number): number {
    return PLAYBACK_SPEEDS[PLAYBACK_SPEEDS.indexOf(speed) + 1] ?? 1;
}

/** The button's label for [speed], as "Speed 1.25×" or "Speed 2×". */
export function speedLabel(speed: number): string {
    return `Speed ${speed}×`;
}
