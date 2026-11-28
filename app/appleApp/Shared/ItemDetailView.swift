import SwiftUI
import SofaKingCore

/// An item's page: its backdrop, details and buttons to play, resume, start over and mark watched. A show adds its
/// seasons, opening on the one with the next episode, and that season's episodes, which play when selected; holding
/// the touch surface on one offers Details, its own page, Play from beginning and Mark watched. Under them are the
/// item's Extras, which play when selected, and More like this, which opens the other item's page.
struct ItemDetailView: View {
    @Environment(AppModel.self) private var model
    let itemId: String
    @State private var state: ItemDetailState = ItemDetailStateLoading.shared
    @State private var watch: Watch?
    @State private var pickedSeason: String?
    @State private var season: ItemDetailState?
    @State private var seasonWatch: Watch?
    @State private var opened: MediaItem?
    @PageLayout private var metrics

    var body: some View {
        Group {
            switch state {
            case let ready as ItemDetailStateReady:
                page(ready.detail)
            case let failed as ItemDetailStateFailed:
                VStack(spacing: 32) {
                    Text(strings.libraryLoadFailed).font(.title2)
                    Text(failed.message).foregroundStyle(.secondary)
                    Button(strings.retry) { model.core.refreshItem(id: itemId) }
                }
            default:
                ProgressView()
            }
        }
        .onAppear {
            watch = model.core.watchItem(id: itemId) { state = $0 }
            // Back from an episode's page keeps seasonId, so the season's watch, canceled on leaving, starts again here.
            if seasonWatch != nil, let id = seasonId {
                seasonWatch?.cancel()
                seasonWatch = model.core.watchItem(id: id) { season = $0 }
            }
        }
        .onDisappear {
            watch?.cancel()
            seasonWatch?.cancel()
        }
        .onChange(of: seasonId, initial: true) { _, id in
            seasonWatch?.cancel()
            season = nil
            guard let id else { return }
            seasonWatch = model.core.watchItem(id: id) { season = $0 }
        }
    }

    /// The season shown under a show: the viewer's pick, else the one with the next episode.
    private var seasonId: String? {
        pickedSeason ?? (state as? ItemDetailStateReady).flatMap { LibraryChoicesKt.initialSeasonId(detail: $0.detail) }
    }

    private func page(_ detail: MediaItemDetail) -> some View {
        let item = detail.item
        return ScrollView {
            VStack(alignment: .leading, spacing: metrics.sectionSpacing) {
                header(detail).pageMargin(metrics)
                if item.kind == .artist {
                    albums(detail.children)
                    if !detail.popular.isEmpty { popular(detail.popular) }
                } else if item.kind == .album {
                    songs(detail.children, album: item)
                }
                let seasons = detail.children.filter { $0.kind == .season }
                if !seasons.isEmpty {
                    seasonPicker(seasons)
                    if let ready = season as? ItemDetailStateReady {
                        episodes(ready.detail.children)
                    } else if season != nil {
                        ProgressView()
                    }
                } else if item.kind == .season {
                    episodes(detail.children)
                }
                if !detail.extras.isEmpty {
                    Section {
                        CardRow {
                            ForEach(detail.extras) { extra in
                                Button { model.vod = VodRequest(item: extra, fromStart: false) } label: { LibraryCard(item: extra, wide: true) }
                                    .buttonStyle(.card)
                            }
                        }
                    } header: {
                        Text("Extras").font(.title3).pageMargin(metrics)
                    }
                }
                if let collection = detail.collection {
                    // The rest of the movie's collection, in release order.
                    let others = collection.items.filter { $0.id != detail.item.id }
                    if !others.isEmpty {
                        Section {
                            CardRow {
                                ForEach(others) { other in
                                    NavigationLink(value: other) { LibraryCard(item: other, wide: false) }
                                        .buttonStyle(.card)
                                        .playsOnPlayPause(other)
                                }
                            }
                        } header: {
                            Text(collection.name).font(.title3)
                        }
                    }
                }
                if !detail.related.isEmpty {
                    Section {
                        CardRow {
                            ForEach(detail.related) { other in
                                NavigationLink(value: other) { LibraryCard(item: other, wide: other.kind == .video) }
                                    .buttonStyle(.card)
                                    .playsOnPlayPause(other)
                            }
                        }
                    } header: {
                        Text("More like this").font(.title3).pageMargin(metrics)
                    }
                }
            }
            .padding(.top, metrics.touch ? 16 : 40)
        }
        .background {
            if let backdrop = item.backdrop {
                Artwork(url: backdrop, title: "")
                    .overlay(LinearGradient(colors: [Color.sofaPlum.opacity(0.5), Color.sofaPlum.opacity(0.95)], startPoint: .top, endPoint: .bottom))
                    .ignoresSafeArea()
            }
        }
        .navigationDestination(item: $opened) { ItemDetailView(itemId: $0.id) }
    }

    /// The poster beside the summary, or above it on a screen too narrow for both.
    @ViewBuilder
    private func header(_ detail: MediaItemDetail) -> some View {
        let item = detail.item
        let height = metrics.detailPoster * 3 / 2
        let poster = Artwork(url: item.poster, title: item.title)
            .frame(width: item.kind.music ? height : metrics.detailPoster, height: height)
            .clipShape(.rect(cornerRadius: 16))
        let text = Group { if item.kind.music { musicSummary(detail) } else { summary(detail) } }
        if metrics.touch {
            ViewThatFits(in: .horizontal) {
                HStack(alignment: .top, spacing: 24) {
                    poster
                    text.frame(minWidth: 0, idealWidth: 400, maxWidth: .infinity, alignment: .leading)
                }
                VStack(alignment: .leading, spacing: 20) {
                    poster
                    text
                }
            }
        } else {
            HStack(alignment: .top, spacing: 60) {
                poster
                text
            }
        }
    }

    /// With Settings › Library › Hide spoilers on, an episode not started yet keeps its overview back and blurs its still.
    private func hidesSpoilers(_ item: MediaItem) -> Bool {
        model.settings?.hideSpoilers == true && LibraryChoicesKt.hidesSpoilers(item: item)
    }

    private func summary(_ detail: MediaItemDetail) -> some View {
        let item = detail.item
        return VStack(alignment: .leading, spacing: 20) {
            if item.kind == .episode, let show = item.showTitle {
                Text(show).font(.headline).foregroundStyle(.secondary)
            }
            Text(item.kind == .episode ? [item.episodeLabel, item.title].compactMap { $0 }.joined(separator: " · ") : item.title)
                .font(.title).bold()
            Text(metaLine(item, ratings: detail.ratings)).foregroundStyle(.secondary)
            if let tagline = detail.tagline, !tagline.isEmpty {
                Text(tagline).italic()
            }
            if let overview = item.overview, !overview.isEmpty {
                if hidesSpoilers(item) {
                    Text(spoilerHidden).italic().foregroundStyle(.secondary)
                } else {
                    Text(overview).lineLimit(6)
                }
            }
            if metrics.touch {
                // Play keeps its words; the rest become icons, named for VoiceOver, where the row is too narrow for them.
                ViewThatFits(in: .horizontal) {
                    HStack(spacing: 12) {
                        primaryButton(detail)
                        secondaryButtons(detail)
                    }
                    HStack(spacing: 12) {
                        primaryButton(detail)
                        secondaryButtons(detail).labelStyle(.iconOnly)
                    }
                }
                .buttonStyle(.bordered)
            } else {
                HStack(spacing: 24) {
                    primaryButton(detail)
                    secondaryButtons(detail)
                }
            }
            if !detail.directors.isEmpty {
                Text("Directed by \(detail.directors.joined(separator: ", "))").font(.caption).foregroundStyle(.secondary)
            }
            if !detail.cast.isEmpty {
                Text("Cast: \(castLine(detail))").font(.caption).foregroundStyle(.secondary).lineLimit(3)
            }
        }
    }

    @ViewBuilder
    private func primaryButton(_ detail: MediaItemDetail) -> some View {
        let item = detail.item
        if let action = LibraryChoicesKt.primaryAction(detail: detail) {
            let play = Button(primaryLabel(action, playsItself: item.kind.playable), systemImage: "play.fill") {
                model.vod = VodRequest(item: action.item, fromStart: false)
            }
            if metrics.touch { play.buttonStyle(.borderedProminent) } else { play }
        }
    }

    /// Play from beginning, Trailer, Mark watched and the watchlist button, those the item offers.
    @ViewBuilder
    private func secondaryButtons(_ detail: MediaItemDetail) -> some View {
        let item = detail.item
        if let action = LibraryChoicesKt.primaryAction(detail: detail), action is PrimaryActionResume {
            Button("Play from beginning", systemImage: "arrow.counterclockwise") {
                model.vod = VodRequest(item: action.item, fromStart: true)
            }
        }
        if let trailer = TrailerDwellKt.trailerOf(detail: detail, kids: false) {
            Button("Trailer", systemImage: "film") { model.vod = VodRequest(item: trailer, fromStart: true) }
        }
        let watched = item.progress?.watched == true || (!item.kind.playable && item.children > 0 && item.unwatched == 0)
        Button(watched ? "Mark unwatched" : "Mark watched", systemImage: watched ? "eye.slash" : "checkmark") {
            model.core.setWatched(item: item, watched: !watched)
        }
        if let marks = model.watchlist, marks.offered, [ItemKind.movie, ItemKind.show, ItemKind.video].contains(item.kind) {
            let listed = model.core.watchlistHasItem(marks: marks, item: item)
            Button(listed ? "Remove from watchlist" : "Add to watchlist", systemImage: listed ? "bookmark.slash" : "bookmark") {
                Task { _ = try? await model.core.toggleWatchlistItem(item: item) }
            }
        }
    }

    /// The first of the cast, each with the role they play where the server knows it.
    private func castLine(_ detail: MediaItemDetail) -> String {
        let roles = Dictionary(detail.people.map { ($0.name, $0.role ?? "") }, uniquingKeysWith: { first, _ in first })
        return detail.cast.prefix(6).map { name in
            if let role = roles[name], !role.isEmpty { return "\(name) (\(role))" }
            return name
        }.joined(separator: ", ")
    }

    /// An artist's or album's names, its year, songs and length, and for an album, Play and Shuffle.
    private func musicSummary(_ detail: MediaItemDetail) -> some View {
        let item = detail.item
        let songs = item.kind == .track ? [item] : detail.children.filter { $0.kind == .track }
        return VStack(alignment: .leading, spacing: 20) {
            if item.kind == .album, let artist = item.artist {
                Text(artist).font(.headline).foregroundStyle(.secondary)
            }
            Text(item.title).font(.title).bold()
            let meta = musicMeta(item, songs: songs, place: detail.studio)
            if !meta.isEmpty {
                Text(meta).foregroundStyle(.secondary)
            }
            if item.kind == .artist, !detail.cast.isEmpty {
                Text("Members: \(detail.cast.prefix(6).joined(separator: ", "))").font(.caption).foregroundStyle(.secondary).lineLimit(2)
            }
            if let overview = item.overview, !overview.isEmpty {
                Text(overview).lineLimit(6)
            }
            if !songs.isEmpty {
                HStack(spacing: metrics.touch ? 12 : 24) {
                    let play = Button("Play", systemImage: "play.fill") { model.playMusic(songs, from: nil) }
                    let shuffle = Button("Shuffle", systemImage: "shuffle") { model.playMusic(songs, from: nil, shuffled: true) }
                    if metrics.touch {
                        play.buttonStyle(.borderedProminent)
                        shuffle.buttonStyle(.bordered)
                    } else {
                        play
                        shuffle
                    }
                }
            }
        }
    }

    /// An album's year, number of songs and length; an artist's year, country and number of albums.
    private func musicMeta(_ item: MediaItem, songs: [MediaItem], place: String?) -> String {
        var parts: [String] = []
        if let year = item.year { parts.append(String(year.intValue)) }
        if item.kind == .artist, let place, !place.isEmpty { parts.append(place) }
        if item.kind == .artist, item.children > 0 {
            parts.append(item.children == 1 ? "1 album" : "\(item.children) albums")
        }
        if !songs.isEmpty {
            parts.append(songs.count == 1 ? "1 song" : "\(songs.count) songs")
            let ms = songs.compactMap { $0.durationMs?.int64Value }.reduce(0, +)
            if ms >= 60_000 {
                parts.append(Duration.milliseconds(ms).formatted(.units(allowed: [.hours, .minutes], width: .abbreviated)))
            }
        }
        if !item.genres.isEmpty { parts.append(item.genres.prefix(3).joined(separator: ", ")) }
        return parts.joined(separator: " · ")
    }

    /// An artist's albums, newest first, as square covers that open the album.
    private func albums(_ albums: [MediaItem]) -> some View {
        Section {
            CardRow {
                ForEach(albums) { album in
                    NavigationLink(value: album) { LibraryCard(item: album, wide: false) }
                        .buttonStyle(.card)
                }
            }
        } header: {
            Text("Albums").font(.title3).pageMargin(metrics)
        }
    }

    /// An album's songs in disc and track order; one selected plays the album from it.
    /// An artist's songs listeners play most, most played first; one selected plays them from it.
    private func popular(_ songs: [MediaItem]) -> some View {
        Section {
            LazyVStack(alignment: .leading, spacing: 12) {
                ForEach(songs) { song in
                    Button { model.playMusic(songs, from: song) } label: {
                        SongRow(song: song, albumArtist: song.artist, showsDisc: false)
                    }
                    .buttonStyle(.card)
                }
            }
            .pageMargin(metrics)
        } header: {
            Text("Popular").font(.title3).pageMargin(metrics)
        }
    }

    private func songs(_ children: [MediaItem], album: MediaItem) -> some View {
        let songs = children.filter { $0.kind == .track }
        let discs = Set(songs.compactMap { $0.disc?.intValue }).count > 1
        return LazyVStack(alignment: .leading, spacing: 12) {
            ForEach(songs) { song in
                Button { model.playMusic(songs, from: song) } label: {
                    SongRow(song: song, albumArtist: album.artist, showsDisc: discs)
                }
                .buttonStyle(.card)
            }
        }
        .pageMargin(metrics)
    }

    private func seasonPicker(_ seasons: [MediaItem]) -> some View {
        ScrollView(.horizontal) {
            HStack(spacing: 20) {
                ForEach(seasons) { s in
                    let label = s.season.map { $0.intValue == 0 ? "Specials" : "Season \($0.intValue)" } ?? s.title
                    if s.id == seasonId {
                        Button(label) { pickedSeason = s.id }.buttonStyle(.borderedProminent)
                    } else {
                        Button(label) { pickedSeason = s.id }.buttonStyle(.bordered)
                    }
                }
            }
            .padding(.vertical, metrics.touch ? 8 : 16)
        }
        .scrollClipDisabled()
        .rowMargins(metrics)
    }

    private func episodes(_ episodes: [MediaItem]) -> some View {
        LazyVStack(alignment: .leading, spacing: metrics.touch ? 8 : 24) {
            ForEach(episodes) { episode in
                Button { model.vod = VodRequest(item: episode, fromStart: false) } label: { EpisodeRow(episode: episode, spoilersHidden: hidesSpoilers(episode)) }
                    .buttonStyle(.card)
                    .contextMenu {
                        Button("Details", systemImage: "info.circle") { opened = episode }
                        if episode.progress?.inProgress == true {
                            Button("Play from beginning", systemImage: "arrow.counterclockwise") {
                                model.vod = VodRequest(item: episode, fromStart: true)
                            }
                        }
                        let watched = episode.progress?.watched == true
                        Button(watched ? "Mark unwatched" : "Mark watched", systemImage: watched ? "eye.slash" : "checkmark") {
                            model.core.setWatched(item: episode, watched: !watched)
                        }
                    }
            }
        }
        .pageMargin(metrics)
    }

    /// Year, running time or seasons, each source's score (or the one rating), content rating and picture.
    private func metaLine(_ item: MediaItem, ratings: [ItemScore]) -> String {
        var parts: [String] = []
        if let year = item.year { parts.append(String(year.intValue)) }
        if item.kind == .show, item.children > 0 {
            parts.append(item.children == 1 ? "1 season" : "\(item.children) seasons")
        } else if let runtime = item.runtime {
            parts.append(runtime)
        }
        if !ratings.isEmpty {
            parts.append(contentsOf: ratings.prefix(4).map(\.label))
        } else if let rating = item.rating {
            parts.append("★ \(rating.doubleValue.formatted(.number.precision(.fractionLength(1))))")
        }
        if let content = item.contentRating { parts.append(content) }
        if let height = item.videoHeight?.intValue { if height >= 2000 { parts.append("4K") } else if height >= 720 { parts.append("HD") } }
        if item.hdr { parts.append("HDR") }
        if item.unreadable { parts.append("Unreadable") }
        if !item.genres.isEmpty { parts.append(item.genres.prefix(3).joined(separator: ", ")) }
        return parts.joined(separator: " · ")
    }

    /// "Resume from 30:00" or "Play" for the item itself; a show names the episode, as in "Resume S2 E2".
    private func primaryLabel(_ action: PrimaryAction, playsItself: Bool) -> String {
        let episode = playsItself ? nil : action.item.episodeLabel
        if let resume = action as? PrimaryActionResume {
            return episode.map { "Resume \($0)" } ?? "Resume from \(playTime(resume.positionMs))"
        }
        return episode.map { "Play \($0)" } ?? "Play"
    }
}

/// A song's number (with its disc's on an album of several), title, its own artist when that is not the album's, and
/// its length.
private struct SongRow: View {
    let song: MediaItem
    let albumArtist: String?
    let showsDisc: Bool
    @PageLayout private var metrics

    var body: some View {
        HStack(spacing: metrics.touch ? 12 : 32) {
            Text(number).font(.headline).monospacedDigit().foregroundStyle(.secondary)
                .frame(width: metrics.touch ? 36 : 80, alignment: .trailing)
            VStack(alignment: .leading, spacing: 4) {
                Text(song.title).font(.headline).lineLimit(1)
                if let artist = song.trackArtist, artist != albumArtist {
                    Text(artist).font(.caption).foregroundStyle(.secondary).lineLimit(1)
                }
            }
            Spacer(minLength: 0)
            if let ms = song.durationMs?.int64Value {
                Text(playTime(ms)).font(.caption).monospacedDigit().foregroundStyle(.secondary)
            }
        }
        .padding(.horizontal, metrics.touch ? 0 : 24)
        .padding(.vertical, metrics.touch ? 10 : 16)
        .rowWidth(metrics)
        #if os(iOS)
        // A tap anywhere along the row plays it, not only on its text.
        .contentShape(.rect)
        #endif
    }

    private var number: String {
        guard let track = song.track?.intValue else { return "" }
        guard showsDisc, let disc = song.disc?.intValue else { return String(track) }
        return String(format: "%d-%02d", disc, track)
    }
}

/// Stands in for an unwatched episode's overview while Hide spoilers is on.
private let spoilerHidden = "Unwatched episode. Hide spoilers keeps its summary back."

/// An episode's still, number, title, running time, air date, overview and progress; with `spoilersHidden` the still
/// is blurred and the overview kept back.
private struct EpisodeRow: View {
    let episode: MediaItem
    let spoilersHidden: Bool
    @PageLayout private var metrics

    var body: some View {
        HStack(alignment: .top, spacing: metrics.touch ? 12 : 32) {
            Artwork(url: episode.backdrop ?? episode.poster, title: episode.title)
                .frame(width: metrics.still, height: metrics.still * 9 / 16)
                .blur(radius: spoilersHidden ? 24 : 0)
                .overlay(alignment: .bottom) {
                    if let progress = episode.progress, progress.inProgress, let fraction = progress.fraction?.doubleValue {
                        ProgressView(value: fraction).padding(10)
                    }
                }
                .clipped()
            VStack(alignment: .leading, spacing: 8) {
                HStack {
                    Text([episode.episodeLabel, episode.title].compactMap { $0 }.joined(separator: " · ")).font(.headline).lineLimit(1)
                    if episode.progress?.watched == true {
                        Image(systemName: "checkmark.circle.fill").accessibilityLabel(strings.libraryWatched)
                    }
                }
                let meta = [episode.runtime, episode.aired].compactMap { $0 }
                if !meta.isEmpty {
                    Text(meta.joined(separator: " · ")).font(.caption).foregroundStyle(.secondary)
                }
                if let overview = episode.overview {
                    if spoilersHidden {
                        Text(spoilerHidden).font(.caption).italic().foregroundStyle(.secondary)
                    } else {
                        Text(overview).font(.caption).lineLimit(3)
                    }
                }
            }
            Spacer(minLength: 0)
        }
        .padding(.vertical, metrics.touch ? 8 : 16)
        .padding(.horizontal, metrics.touch ? 0 : 16)
        .rowWidth(metrics)
        #if os(iOS)
        // A tap anywhere along the row plays it, not only on its text.
        .contentShape(.rect)
        #endif
    }
}

/// A position as `m:ss`, or `h:mm:ss` from an hour on.
func playTime(_ ms: Int64) -> String {
    let seconds = Int(ms / 1000)
    let (h, m, s) = (seconds / 3600, seconds / 60 % 60, seconds % 60)
    return h > 0 ? String(format: "%d:%02d:%02d", h, m, s) : String(format: "%d:%02d", m, s)
}
