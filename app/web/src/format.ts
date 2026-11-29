/** `1 h 52 min` for a length in milliseconds; empty when it is not known. */
export function length(ms: number | null | undefined): string {
    if (!ms || ms <= 0) return '';
    const minutes = Math.round(ms / 60_000);
    const hours = Math.floor(minutes / 60);
    if (hours === 0) return `${minutes} min`;
    return minutes % 60 === 0 ? `${hours} h` : `${hours} h ${minutes % 60} min`;
}

/** `1:02:03` or `2:03` for a position in seconds. */
export function position(seconds: number): string {
    const whole = Math.max(0, Math.floor(seconds));
    const h = Math.floor(whole / 3600);
    const m = Math.floor((whole % 3600) / 60);
    const s = String(whole % 60).padStart(2, '0');
    return h > 0 ? `${h}:${String(m).padStart(2, '0')}:${s}` : `${m}:${s}`;
}

/** The first letters of a name's first and last words, which stand in for a photo. */
export function initials(name: string): string {
    const words = name.split(/\s+/).filter(Boolean);
    const picked = words.length > 1 ? [words[0], words[words.length - 1]] : words;
    return picked.map((word) => (word ?? '').charAt(0).toUpperCase()).join('');
}

const EXTRA_LABELS: Record<string, string> = {
    trailer: 'Trailer',
    featurette: 'Featurette',
    behind_the_scenes: 'Behind the scenes',
    deleted_scene: 'Deleted scene',
    interview: 'Interview',
    scene: 'Scene',
    short: 'Short',
};

/** What an extra is, as core names its kind; one the page does not know is an Extra. */
export function extraLabel(kind: string | null | undefined): string {
    return EXTRA_LABELS[kind ?? ''] ?? 'Extra';
}

/** What a page calls the items under it: a show's seasons, an artist's albums, an album's songs, else episodes. */
export function childrenHeading(kind: string): string {
    switch (kind) {
        case 'show':
            return 'Seasons';
        case 'artist':
            return 'Albums';
        case 'album':
            return 'Songs';
        default:
            return 'Episodes';
    }
}
