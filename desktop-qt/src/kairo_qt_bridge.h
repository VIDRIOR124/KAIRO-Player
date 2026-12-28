#pragma once

#include "kairo_art_provider.h"
#include "app_backend.h"

#include <QAbstractListModel>
#include <QColor>
#include <QElapsedTimer>
#include <QObject>
#include <QString>
#include <QTimer>
#include <QVariantList>
#include <QVariantMap>
#include <array>
#include <atomic>
#include <memory>
#include <unordered_set>
#include <vector>

namespace kairo::qt {

class TrackListModel : public QAbstractListModel {
    Q_OBJECT
    Q_PROPERTY(int count READ rowCount NOTIFY countChanged)
public:
    enum Roles {
        IdRole = Qt::UserRole + 1,
        TitleRole,
        ArtistRole,
        AlbumRole,
        BadgeRole,
        TierRole,
        ExtensionRole,
        DurationTextRole,
        IsFavoriteRole,
        IsDsdRole,
        IsCurrentRole,
        SampleRateHzRole,
        BitDepthRole,
        SpecTextRole
    };

    explicit TrackListModel(QObject* parent = nullptr);

    int rowCount(const QModelIndex& parent = QModelIndex()) const override;
    QVariant data(const QModelIndex& index, int role) const override;
    QHash<int, QByteArray> roleNames() const override;

    void setItems(std::vector<hifi::native::TrackRecord> items,
                  const std::unordered_set<std::string>& favs,
                  const QString& currentId);
    void setCurrentId(const QString& currentId);
    void setFavorites(const std::unordered_set<std::string>& favs);

signals:
    void countChanged();

private:
    std::vector<hifi::native::TrackRecord> items_;
    std::unordered_set<std::string> favs_;
    QString currentId_;
};

struct LyricTimelineItem {
    int64_t t = 0;
    int64_t endT = 0;
    bool isBreak = false;
    QString text;
    QVariantList words; // each: { text: QString, t0: double, t1: double }
};

class LyricsListModel : public QAbstractListModel {
    Q_OBJECT
    Q_PROPERTY(int count READ rowCount NOTIFY countChanged)
public:
    enum Roles {
        TimestampMsRole = Qt::UserRole + 1,
        EndMsRole,
        IsBreakRole,
        TextRole,
        WordsRole
    };

    explicit LyricsListModel(QObject* parent = nullptr);

    int rowCount(const QModelIndex& parent = QModelIndex()) const override;
    QVariant data(const QModelIndex& index, int role) const override;
    QHash<int, QByteArray> roleNames() const override;

    void setTimeline(std::vector<LyricTimelineItem> items);
    const std::vector<LyricTimelineItem>& items() const { return items_; }

signals:
    void countChanged();

private:
    std::vector<LyricTimelineItem> items_;
};

class DeviceListModel : public QAbstractListModel {
    Q_OBJECT
    Q_PROPERTY(int count READ rowCount NOTIFY countChanged)
public:
    enum Roles {
        IdRole = Qt::UserRole + 1,
        NameRole,
        BackendRole,
        MaxRateKhzRole,
        IsDefaultRole,
        SupportsAsioRole,
        SupportsDsdRole,
        HasProfileRole,
        IsSelectedRole
    };

    explicit DeviceListModel(QObject* parent = nullptr);

    int rowCount(const QModelIndex& parent = QModelIndex()) const override;
    QVariant data(const QModelIndex& index, int role) const override;
    QHash<int, QByteArray> roleNames() const override;

    void setDevices(std::vector<hifi::win::AudioDeviceDescriptor> devs,
                    const QString& selectedId,
                    const std::unordered_set<std::string>& profileIds);
    void setSelectedId(const QString& selectedId);
    void setProfileIds(const std::unordered_set<std::string>& profileIds);

signals:
    void countChanged();

private:
    std::vector<hifi::win::AudioDeviceDescriptor> devs_;
    QString selectedId_;
    std::unordered_set<std::string> profileIds_;
};

class KairoQtBridge : public QObject {
    Q_OBJECT
    Q_PROPERTY(TrackListModel* tracks READ tracks CONSTANT)
    Q_PROPERTY(TrackListModel* queue READ queue CONSTANT)
    Q_PROPERTY(LyricsListModel* lyrics READ lyrics CONSTANT)
    Q_PROPERTY(DeviceListModel* devices READ devices CONSTANT)

    // Playback & telemetry state
    Q_PROPERTY(bool isPlaying READ isPlaying NOTIFY stateChanged)
    Q_PROPERTY(bool isPaused READ isPaused NOTIFY stateChanged)
    Q_PROPERTY(bool isDsd READ isDsd NOTIFY stateChanged)
    Q_PROPERTY(bool isBitPerfect READ isBitPerfect NOTIFY stateChanged)
    Q_PROPERTY(bool isExclusive READ isExclusive NOTIFY stateChanged)
    Q_PROPERTY(bool isFavorite READ isFavorite NOTIFY stateChanged)
    Q_PROPERTY(bool eqEnabled READ eqEnabled NOTIFY stateChanged)
    Q_PROPERTY(bool muted READ muted NOTIFY stateChanged)
    Q_PROPERTY(bool lyricsSynced READ lyricsSynced NOTIFY lyricsChanged)
    Q_PROPERTY(bool lyricsLoading READ lyricsLoading NOTIFY lyricsChanged)
    Q_PROPERTY(bool scanning READ scanning NOTIFY stateChanged)

    Q_PROPERTY(QString currentTrackId READ currentTrackId NOTIFY trackChanged)
    Q_PROPERTY(bool currentHasArt READ currentHasArt NOTIFY trackChanged)
    Q_PROPERTY(QString title READ title NOTIFY trackChanged)
    Q_PROPERTY(QString artist READ artist NOTIFY trackChanged)
    Q_PROPERTY(QString album READ album NOTIFY trackChanged)
    Q_PROPERTY(QString formatLabel READ formatLabel NOTIFY stateChanged)
    Q_PROPERTY(QString transportLabel READ transportLabel NOTIFY stateChanged)
    Q_PROPERTY(QString qualityBadge READ qualityBadge NOTIFY trackChanged)
    Q_PROPERTY(QString dacName READ dacName NOTIFY stateChanged)
    Q_PROPERTY(QString selectedDeviceId READ selectedDeviceId NOTIFY stateChanged)
    Q_PROPERTY(int selectedOutputMode READ selectedOutputMode NOTIFY stateChanged)
    Q_PROPERTY(int outputRateHz READ outputRateHz NOTIFY stateChanged)
    Q_PROPERTY(int outputBits READ outputBits NOTIFY stateChanged)
    Q_PROPERTY(QString volumeMode READ volumeMode NOTIFY stateChanged)
    Q_PROPERTY(quint64 callbacks READ callbacks NOTIFY stateChanged)
    Q_PROPERTY(quint32 underruns READ underruns NOTIFY stateChanged)

    Q_PROPERTY(QString shuffleMode READ shuffleMode NOTIFY stateChanged)
    Q_PROPERTY(QString repeatMode READ repeatMode NOTIFY stateChanged)
    Q_PROPERTY(QString srcNodeText READ srcNodeText NOTIFY stateChanged)
    Q_PROPERTY(QString dspNodeText READ dspNodeText NOTIFY stateChanged)
    Q_PROPERTY(QString outNodeText READ outNodeText NOTIFY stateChanged)
    Q_PROPERTY(QString modeTagText READ modeTagText NOTIFY stateChanged)
    Q_PROPERTY(QString scanProgress READ scanProgress NOTIFY stateChanged)
    Q_PROPERTY(QString activeView READ activeView NOTIFY filterChanged)
    Q_PROPERTY(QString searchQuery READ searchQuery NOTIFY filterChanged)
    Q_PROPERTY(QString sortMode READ sortMode WRITE setSortMode NOTIFY filterChanged)

    // Drilldown
    Q_PROPERTY(bool inDrilldown READ inDrilldown NOTIFY filterChanged)
    Q_PROPERTY(QString drilldownTitle READ drilldownTitle NOTIFY filterChanged)
    Q_PROPERTY(QString drilldownKind READ drilldownKind NOTIFY filterChanged)
    Q_PROPERTY(QString drilldownValue READ drilldownValue NOTIFY filterChanged)

    // Audio prefs & DSP
    Q_PROPERTY(bool gaplessEnabled READ gaplessEnabled NOTIFY prefsChanged)
    Q_PROPERTY(bool dsdPcmForced READ dsdPcmForced NOTIFY prefsChanged)
    Q_PROPERTY(bool smartRewindEnabled READ smartRewindEnabled NOTIFY prefsChanged)
    Q_PROPERTY(QString replayGainMode READ replayGainMode NOTIFY prefsChanged)
    Q_PROPERTY(QString crossfeedMode READ crossfeedMode NOTIFY prefsChanged)
    Q_PROPERTY(QString resampleMode READ resampleMode NOTIFY prefsChanged)
    Q_PROPERTY(QString pcmToDsdMode READ pcmToDsdMode NOTIFY prefsChanged)
    Q_PROPERTY(int sleepTimerRemainingSec READ sleepTimerRemainingSec NOTIFY stateChanged)
    Q_PROPERTY(bool sleepTimerEndOfTrack READ sleepTimerEndOfTrack NOTIFY stateChanged)

    // 10-band Parametric EQ
    Q_PROPERTY(double eqPreampDb READ eqPreampDb NOTIFY eqChanged)
    Q_PROPERTY(QString eqPresetName READ eqPresetName NOTIFY eqChanged)
    Q_PROPERTY(QVariantList eqBands READ eqBands NOTIFY eqChanged)
    Q_PROPERTY(int eqRevision READ eqRevision NOTIFY eqChanged)

    // Integrations & Connect LAN
    Q_PROPERTY(bool discordEnabled READ discordEnabled NOTIFY prefsChanged)
    Q_PROPERTY(bool discordConnected READ discordConnected NOTIFY stateChanged)
    Q_PROPERTY(QString discordClientId READ discordClientId NOTIFY prefsChanged)
    Q_PROPERTY(bool lastfmEnabled READ lastfmEnabled NOTIFY prefsChanged)
    Q_PROPERTY(bool lastfmAuthenticated READ lastfmAuthenticated NOTIFY prefsChanged)
    Q_PROPERTY(QString lastfmUsername READ lastfmUsername NOTIFY prefsChanged)
    Q_PROPERTY(QString lastfmApiKey READ lastfmApiKey NOTIFY prefsChanged)
    Q_PROPERTY(int lastfmScrobbleCount READ lastfmScrobbleCount NOTIFY stateChanged)
    Q_PROPERTY(QVariantMap hotkeys READ hotkeys NOTIFY prefsChanged)

    Q_PROPERTY(QString localIp READ localIp CONSTANT)
    Q_PROPERTY(QString localDeviceName READ localDeviceName CONSTANT)
    Q_PROPERTY(QString connectPin READ connectPin NOTIFY connectChanged)
    Q_PROPERTY(bool controllingRemote READ controllingRemote NOTIFY connectChanged)
    Q_PROPERTY(QString activeRemoteName READ activeRemoteName NOTIFY connectChanged)
    Q_PROPERTY(QVariantList peers READ peers NOTIFY connectChanged)
    Q_PROPERTY(QVariantList savedPeers READ savedPeers NOTIFY connectChanged)
    Q_PROPERTY(QVariantList trustedDevices READ trustedDevices NOTIFY connectChanged)

    // Remote LAN Library (streaming + downloads)
    Q_PROPERTY(QString browsedPeerId READ browsedPeerId NOTIFY remoteLibraryChanged)
    Q_PROPERTY(QString browsedPeerName READ browsedPeerName NOTIFY remoteLibraryChanged)
    Q_PROPERTY(QVariantList remoteLibrary READ remoteLibrary NOTIFY remoteLibraryChanged)
    Q_PROPERTY(bool remoteLibraryLoading READ remoteLibraryLoading NOTIFY remoteLibraryChanged)
    Q_PROPERTY(QString remoteStreamingTrackId READ remoteStreamingTrackId NOTIFY remoteLibraryChanged)
    Q_PROPERTY(QVariantMap remoteDownloadStates READ remoteDownloadStates NOTIFY remoteLibraryChanged)
    Q_PROPERTY(bool bulkSyncActive READ bulkSyncActive NOTIFY remoteLibraryChanged)
    Q_PROPERTY(QString bulkSyncStatus READ bulkSyncStatus NOTIFY remoteLibraryChanged)

    // Auto-Updater (GitHub Releases)
    Q_PROPERTY(QString appVersion READ appVersion CONSTANT)
    Q_PROPERTY(QVariantMap updateState READ updateState NOTIFY updateChanged)

    // Grouped library views for QML cards
    Q_PROPERTY(QVariantList recentAlbums READ recentAlbums NOTIFY libraryStatsChanged)
    Q_PROPERTY(QVariantList hiResAlbums READ hiResAlbums NOTIFY libraryStatsChanged)
    Q_PROPERTY(QVariantList favoriteTracksList READ favoriteTracksList NOTIFY libraryStatsChanged)
    Q_PROPERTY(QVariantList topGenres READ topGenres NOTIFY libraryStatsChanged)
    Q_PROPERTY(QVariantList allAlbums READ allAlbums NOTIFY libraryStatsChanged)
    Q_PROPERTY(QVariantList allArtists READ allArtists NOTIFY libraryStatsChanged)
    Q_PROPERTY(QVariantList allGenres READ allGenres NOTIFY libraryStatsChanged)
    Q_PROPERTY(QVariantList allComposers READ allComposers NOTIFY libraryStatsChanged)
    Q_PROPERTY(QVariantList savedFolders READ savedFolders NOTIFY libraryStatsChanged)
    Q_PROPERTY(QVariantList playlists READ playlists NOTIFY libraryStatsChanged)
    Q_PROPERTY(QVariantList gearProfiles READ gearProfiles NOTIFY prefsChanged)

    Q_PROPERTY(int volumePercent READ volumePercent NOTIFY stateChanged)
    Q_PROPERTY(double positionSec READ positionSec NOTIFY progressChanged)
    Q_PROPERTY(double livePositionSec READ livePositionSec NOTIFY livePositionChanged)
    Q_PROPERTY(double durationSec READ durationSec NOTIFY progressChanged)
    Q_PROPERTY(double lyricOffsetSec READ lyricOffsetSec NOTIFY lyricsChanged)
    Q_PROPERTY(int activeLyricIndex READ activeLyricIndex NOTIFY lyricsChanged)
    Q_PROPERTY(double liveLyricPosMs READ liveLyricPosMs NOTIFY liveLyricPosChanged)
    Q_PROPERTY(bool lyricsAnimActive READ lyricsAnimActive WRITE setLyricsAnimActive NOTIFY lyricsAnimActiveChanged)

    Q_PROPERTY(int totalTracks READ totalTracks NOTIFY libraryStatsChanged)
    Q_PROPERTY(int hiResCount READ hiResCount NOTIFY libraryStatsChanged)
    Q_PROPERTY(int dsdCount READ dsdCount NOTIFY libraryStatsChanged)
    Q_PROPERTY(int favoriteCount READ favoriteCount NOTIFY libraryStatsChanged)

    Q_PROPERTY(QColor accent1 READ accent1 NOTIFY trackChanged)
    Q_PROPERTY(QColor accent2 READ accent2 NOTIFY trackChanged)
    Q_PROPERTY(QColor effectiveAccent READ effectiveAccent NOTIFY uiPrefsChanged)
    Q_PROPERTY(QColor accentOnFill READ accentOnFill NOTIFY uiPrefsChanged)
    Q_PROPERTY(QVariantMap tonalPalette READ tonalPalette NOTIFY uiPrefsChanged)
    Q_PROPERTY(QString iconFontFamily READ iconFontFamily CONSTANT)
    Q_PROPERTY(double artworkLuminance READ artworkLuminance NOTIFY trackChanged)
    Q_PROPERTY(QVariantMap designConfig READ designConfig NOTIFY uiPrefsChanged)
    Q_PROPERTY(QString language READ language WRITE setLanguage NOTIFY uiPrefsChanged)
    Q_PROPERTY(bool dynamicAccent READ dynamicAccent WRITE setDynamicAccent NOTIFY uiPrefsChanged)
    Q_PROPERTY(QString lyricsStyle READ lyricsStyle WRITE setLyricsStyle NOTIFY uiPrefsChanged)
    Q_PROPERTY(bool showObi READ showObi WRITE setShowObi NOTIFY uiPrefsChanged)
    Q_PROPERTY(bool songsGridMode READ songsGridMode WRITE setSongsGridMode NOTIFY uiPrefsChanged)
    Q_PROPERTY(bool backendUsingPort READ backendUsingPort CONSTANT)

    // Live Radio
    Q_PROPERTY(bool isLiveRadio READ isLiveRadio NOTIFY radioChanged)
    Q_PROPERTY(QString activeRadioName READ activeRadioName NOTIFY radioChanged)
    Q_PROPERTY(QString activeRadioCountry READ activeRadioCountry NOTIFY radioChanged)
    Q_PROPERTY(QString activeRadioCodec READ activeRadioCodec NOTIFY radioChanged)
    Q_PROPERTY(int activeRadioBitrate READ activeRadioBitrate NOTIFY radioChanged)
    Q_PROPERTY(QString activeRadioFavicon READ activeRadioFavicon NOTIFY radioChanged)
    Q_PROPERTY(QVariantList radioStations READ radioStations NOTIFY radioChanged)
    Q_PROPERTY(QVariantList radioFavorites READ radioFavorites NOTIFY radioChanged)
    Q_PROPERTY(bool radioLoading READ radioLoading NOTIFY radioChanged)

    // Open Discovery Catalog (Música Libre)
    Q_PROPERTY(QVariantList discoveryTracks READ discoveryTracks NOTIFY discoveryChanged)
    Q_PROPERTY(bool discoveryLoading READ discoveryLoading NOTIFY discoveryChanged)
    Q_PROPERTY(QString discoveryGenre READ discoveryGenre NOTIFY discoveryChanged)
    Q_PROPERTY(QString discoveryError READ discoveryError NOTIFY discoveryChanged)

    // Real-time stereo IEC audio meters (zero-alloc)
    Q_PROPERTY(double meterRmsL READ meterRmsL NOTIFY metersChanged)
    Q_PROPERTY(double meterRmsR READ meterRmsR NOTIFY metersChanged)
    Q_PROPERTY(double meterPeakL READ meterPeakL NOTIFY metersChanged)
    Q_PROPERTY(double meterPeakR READ meterPeakR NOTIFY metersChanged)
    Q_PROPERTY(double meterPhaseCorr READ meterPhaseCorr NOTIFY metersChanged)
    Q_PROPERTY(QString meterDbL READ meterDbL NOTIFY metersChanged)
    Q_PROPERTY(QString meterDbR READ meterDbR NOTIFY metersChanged)

    // Telegram (Bot remote control + neutral MTProto target list)
    Q_PROPERTY(bool telegramBotEnabled READ telegramBotEnabled NOTIFY telegramChanged)
    Q_PROPERTY(QString telegramBotToken READ telegramBotToken NOTIFY telegramChanged)
    Q_PROPERTY(QString telegramBotStatus READ telegramBotStatus NOTIFY telegramChanged)
    Q_PROPERTY(QVariantList telegramSavedBots READ telegramSavedBots NOTIFY telegramChanged)
    Q_PROPERTY(bool tdlibAvailable READ tdlibAvailable CONSTANT)

public:
    explicit KairoQtBridge(QObject* parent = nullptr);
    ~KairoQtBridge() override;

    bool start();
    void stop();

    KairoArtCache* artCache() const { return artCache_.get(); }
    KairoNetArtCache* netArtCache() const { return netArtCache_.get(); }
    std::array<float, 64> sampleWaveform() const;

    TrackListModel* tracks() const { return tracksModel_; }
    TrackListModel* queue() const { return queueModel_; }
    LyricsListModel* lyrics() const { return lyricsModel_; }
    DeviceListModel* devices() const { return devicesModel_; }

    bool isPlaying() const { return isPlaying_; }
    bool isPaused() const { return isPaused_; }
    bool isDsd() const { return isDsd_; }
    bool isBitPerfect() const { return isBitPerfect_; }
    bool isExclusive() const { return isExclusive_; }
    bool isFavorite() const { return isFavorite_; }
    bool eqEnabled() const { return eqEnabled_; }
    bool muted() const { return muted_; }
    bool lyricsSynced() const { return lyricsSynced_; }
    bool lyricsLoading() const { return lyricsLoading_; }
    bool scanning() const { return scanning_; }

    QString currentTrackId() const { return currentTrackId_; }
    bool currentHasArt() const { return currentHasArt_; }
    QString title() const { return title_; }
    QString artist() const { return artist_; }
    QString album() const { return album_; }
    QString formatLabel() const { return formatLabel_; }
    QString transportLabel() const { return transportLabel_; }
    QString qualityBadge() const { return qualityBadge_; }
    QString dacName() const { return dacName_; }
    QString selectedDeviceId() const { return selectedDeviceId_; }
    int selectedOutputMode() const { return selectedOutputMode_; }
    int outputRateHz() const { return outputRateHz_; }
    int outputBits() const { return outputBits_; }
    QString volumeMode() const { return volumeMode_; }
    quint64 callbacks() const { return callbacks_; }
    quint32 underruns() const { return underruns_; }

    QString shuffleMode() const { return shuffleMode_; }
    QString repeatMode() const { return repeatMode_; }
    QString srcNodeText() const { return srcNodeText_; }
    QString dspNodeText() const { return dspNodeText_; }
    QString outNodeText() const { return outNodeText_; }
    QString modeTagText() const { return modeTagText_; }
    QString scanProgress() const { return scanProgress_; }
    QString activeView() const { return activeView_; }
    QString searchQuery() const { return searchQuery_; }
    QString sortMode() const { return sortMode_; }
    void setSortMode(const QString& mode);

    bool inDrilldown() const { return !drilldownKind_.isEmpty(); }
    QString drilldownTitle() const { return drilldownTitle_; }
    QString drilldownKind() const { return drilldownKind_; }
    QString drilldownValue() const { return drilldownValue_; }

    bool gaplessEnabled() const { return gaplessEnabled_; }
    bool dsdPcmForced() const { return dsdPcmForced_; }
    bool smartRewindEnabled() const { return smartRewindEnabled_; }
    QString replayGainMode() const { return replayGainMode_; }
    QString crossfeedMode() const { return crossfeedMode_; }
    QString resampleMode() const { return resampleMode_; }
    QString pcmToDsdMode() const { return pcmToDsdMode_; }
    int sleepTimerRemainingSec() const { return sleepTimerRemainingSec_; }
    bool sleepTimerEndOfTrack() const { return sleepTimerEndOfTrack_; }

    double eqPreampDb() const { return eqPreampDb_; }
    QString eqPresetName() const { return eqPresetName_; }
    QVariantList eqBands() const { return eqBands_; }
    int eqRevision() const { return eqRevision_; }

    bool discordEnabled() const { return discordEnabled_; }
    bool discordConnected() const { return discordConnected_; }
    QString discordClientId() const { return discordClientId_; }
    bool lastfmEnabled() const { return lastfmEnabled_; }
    bool lastfmAuthenticated() const { return lastfmAuthenticated_; }
    QString lastfmUsername() const { return lastfmUsername_; }
    QString lastfmApiKey() const { return lastfmApiKey_; }
    int lastfmScrobbleCount() const { return lastfmScrobbleCount_; }
    QVariantMap hotkeys() const { return hotkeys_; }

    QString localIp() const { return localIp_; }
    QString localDeviceName() const { return localDeviceName_; }
    QString connectPin() const { return connectPin_; }
    bool controllingRemote() const { return controllingRemote_; }
    QString activeRemoteName() const { return activeRemoteName_; }
    QVariantList peers() const { return peers_; }
    QVariantList savedPeers() const { return savedPeers_; }
    QVariantList trustedDevices() const { return trustedDevices_; }

    QString browsedPeerId() const { return browsedPeerId_; }
    QString browsedPeerName() const { return browsedPeerName_; }
    QVariantList remoteLibrary() const { return remoteLibrary_; }
    bool remoteLibraryLoading() const { return remoteLibraryLoading_; }
    QString remoteStreamingTrackId() const { return remoteStreamingTrackId_; }
    QVariantMap remoteDownloadStates() const { return remoteDownloadStates_; }
    bool bulkSyncActive() const { return bulkSyncActive_; }
    QString bulkSyncStatus() const { return bulkSyncStatus_; }

    QString appVersion() const;
    QVariantMap updateState() const { return updateState_; }

    QVariantList recentAlbums() const { return recentAlbums_; }
    QVariantList hiResAlbums() const { return hiResAlbums_; }
    QVariantList favoriteTracksList() const { return favoriteTracksList_; }
    QVariantList topGenres() const { return topGenres_; }
    QVariantList allAlbums() const { return allAlbums_; }
    QVariantList allArtists() const { return allArtists_; }
    QVariantList allGenres() const { return allGenres_; }
    QVariantList allComposers() const { return allComposers_; }
    QVariantList savedFolders() const { return savedFolders_; }
    QVariantList playlists() const { return playlists_; }
    QVariantList gearProfiles() const { return gearProfiles_; }

    int volumePercent() const { return volumePercent_; }
    double positionSec() const { return positionSec_; }
    double livePositionSec() const { return livePositionSec_; }
    double durationSec() const { return durationSec_; }
    double lyricOffsetSec() const { return lyricOffsetSec_; }
    int activeLyricIndex() const { return activeLyricIndex_; }
    double liveLyricPosMs() const { return liveLyricPosMs_; }
    bool lyricsAnimActive() const { return lyricsAnimActive_; }
    void setLyricsAnimActive(bool active);

    int totalTracks() const { return totalTracks_; }
    int hiResCount() const { return hiResCount_; }
    int dsdCount() const { return dsdCount_; }
    int favoriteCount() const { return favoriteCount_; }

    QColor accent1() const { return accent1_; }
    QColor accent2() const { return accent2_; }
    QColor effectiveAccent() const;
    QColor accentOnFill() const;
    QVariantMap tonalPalette() const;
    QString iconFontFamily() const { return iconFontFamily_; }
    void setIconFontFamily(const QString& fam) { iconFontFamily_ = fam; }
    double artworkLuminance() const { return artworkLuminance_; }
    QVariantMap designConfig() const { return designConfig_; }
    QString language() const { return language_; }
    void setLanguage(const QString& lang);
    bool dynamicAccent() const { return dynamicAccent_; }
    void setDynamicAccent(bool enabled);
    QString lyricsStyle() const { return lyricsStyle_; }
    void setLyricsStyle(const QString& style);
    bool showObi() const { return showObi_; }
    void setShowObi(bool enabled);
    bool songsGridMode() const { return songsGridMode_; }
    void setSongsGridMode(bool enabled);
    bool backendUsingPort() const { return backendUsingPort_; }

    bool isLiveRadio() const { return isLiveRadio_; }
    QString activeRadioName() const { return activeRadioName_; }
    QString activeRadioCountry() const { return activeRadioCountry_; }
    QString activeRadioCodec() const { return activeRadioCodec_; }
    int activeRadioBitrate() const { return activeRadioBitrate_; }
    QString activeRadioFavicon() const { return activeRadioFavicon_; }
    QVariantList radioStations() const { return radioStations_; }
    QVariantList radioFavorites() const { return radioFavorites_; }
    bool radioLoading() const { return radioLoading_; }

    QVariantList discoveryTracks() const { return discoveryTracks_; }
    bool discoveryLoading() const { return discoveryLoading_; }
    QString discoveryGenre() const { return discoveryGenre_; }
    QString discoveryError() const { return discoveryError_; }

    double meterRmsL() const { return meterRmsL_; }
    double meterRmsR() const { return meterRmsR_; }
    double meterPeakL() const { return meterPeakL_; }
    double meterPeakR() const { return meterPeakR_; }
    double meterPhaseCorr() const { return meterPhaseCorr_; }
    QString meterDbL() const { return meterDbL_; }
    QString meterDbR() const { return meterDbR_; }

    bool telegramBotEnabled() const { return telegramBotEnabled_; }
    QString telegramBotToken() const { return telegramBotToken_; }
    QString telegramBotStatus() const { return telegramBotStatus_; }
    QVariantList telegramSavedBots() const { return telegramSavedBots_; }
    bool tdlibAvailable() const { return tdlibAvailable_; }

    // Design Studio persistence
    Q_INVOKABLE void updateDesign(const QVariantMap& patch);
    Q_INVOKABLE void applyDesignPreset(const QString& presetId);
    Q_INVOKABLE void applyStyleArchitecture(const QString& archId);
    Q_INVOKABLE void resetDesign();

    // Live Radio actions
    Q_INVOKABLE void fetchRadioStationsAsync(const QString& country, const QString& tag, const QString& query);
    Q_INVOKABLE void playRadioStation(const QVariantMap& station);
    Q_INVOKABLE void toggleRadioFavorite(const QVariantMap& station);
    Q_INVOKABLE void addCustomRadioStation(const QString& name, const QString& url);
    Q_INVOKABLE void nextRadioStation();
    Q_INVOKABLE void prevRadioStation();

    // Discovery catalog actions
    Q_INVOKABLE void fetchDiscoveryCatalogAsync(const QString& genre, const QString& query);
    Q_INVOKABLE void playRemoteUrlTrack(const QString& url, const QString& title, const QString& artist, const QString& album, const QString& format);
    Q_INVOKABLE bool isTrackOwnedLocally(const QString& title, const QString& artist, const QString& fileName) const;

    // Telegram configuration
    Q_INVOKABLE void setTelegramBotConfig(bool enabled, const QString& token);
    Q_INVOKABLE void addTelegramBotTarget(const QString& username);
    Q_INVOKABLE void removeTelegramBotTarget(const QString& username);

    // Used only by --bench-waveform visual verification harness
    void loadDemoLyricsForBench(std::vector<hifi::native::LyricLineItem> rawLines, double posSec, double durSec);
    void triggerRealLyricsForBench(const QString& trackId);
    void startBenchPlaybackAt(double posSec);

    // Driven by QML FrameAnimation at exact native monitor VSync (e.g. 165Hz)
    Q_INVOKABLE void stepLiveClock();
    Q_INVOKABLE void stepProgressClock();
    Q_INVOKABLE void stepMeters();
    Q_INVOKABLE void forceSyncLyricsNow();
    Q_INVOKABLE void trimMemoryOnMinimize();
    Q_INVOKABLE QString netImageUrl(const QString& rawUrl) const;

    // Playback
    Q_INVOKABLE void playTrack(const QString& trackId);
    Q_INVOKABLE void playShuffleAll();
    Q_INVOKABLE void playCurrentList(bool shuffle);
    Q_INVOKABLE void playCollection(const QString& filterKind, const QString& filterValue, bool shuffle);
    Q_INVOKABLE void togglePlayPause();
    Q_INVOKABLE void nextTrack();
    Q_INVOKABLE void prevTrack();
    Q_INVOKABLE void seekSeconds(double sec);
    Q_INVOKABLE void setVolume(int pct);
    Q_INVOKABLE void toggleMute();
    Q_INVOKABLE void cycleShuffle();
    Q_INVOKABLE void cycleRepeat();

    // Library / Drilldown / Collections / Queue
    Q_INVOKABLE void setFilter(const QString& viewName, const QString& query);
    Q_INVOKABLE void openDrilldown(const QString& title, const QString& filterKind, const QString& filterValue);
    Q_INVOKABLE void closeDrilldown();
    Q_INVOKABLE void toggleFavorite(const QString& trackId);
    Q_INVOKABLE void addToQueue(const QString& trackId);
    Q_INVOKABLE void removeFromQueue(int index);
    Q_INVOKABLE void clearUpNext();
    Q_INVOKABLE void jumpQueue(int index);
    Q_INVOKABLE void createPlaylist(const QString& name, const QString& initialTrackId);
    Q_INVOKABLE void addTrackToPlaylist(const QString& playlistId, const QString& trackId);
    Q_INVOKABLE void deletePlaylist(const QString& playlistId);
    Q_INVOKABLE void pickFolder();
    Q_INVOKABLE void removeFolder(const QString& path);
    Q_INVOKABLE void pickFile();
    Q_INVOKABLE void rescanLibrary();

    // DAC & DSP & EQ & AutoEQ & Prefs
    Q_INVOKABLE void refreshDevices();
    Q_INVOKABLE void setOutput(const QString& deviceId, int mode);
    Q_INVOKABLE void saveGearProfile();
    Q_INVOKABLE void deleteGearProfile(const QString& deviceId);
    Q_INVOKABLE void setGapless(bool enabled);
    Q_INVOKABLE void setDsdPcmForced(bool forced);
    Q_INVOKABLE void setReplayGain(const QString& mode);
    Q_INVOKABLE void setCrossfeed(const QString& mode);
    Q_INVOKABLE void setResample(const QString& mode);
    Q_INVOKABLE void setPcmToDsd(const QString& mode);
    Q_INVOKABLE void setSmartRewind(bool enabled);
    Q_INVOKABLE void setSleepTimer(int minutes);

    Q_INVOKABLE void setEqEnabled(bool enabled);
    Q_INVOKABLE void setEqPreamp(double preampDb);
    Q_INVOKABLE void setEqBand(int idx, bool enabled, int type, double freqHz, double gainDb, double q);
    Q_INVOKABLE void applyEqPreset(const QString& presetName);
    Q_INVOKABLE void autoHeadroomEq();
    Q_INVOKABLE void importEqText(const QString& rawTxt);
    Q_INVOKABLE void importEqFile();
    Q_INVOKABLE void exportEqFile();
    Q_INVOKABLE void setHotkey(const QString& action, const QString& spec);
    Q_INVOKABLE QVariantList eqPresetNames() const;
    Q_INVOKABLE double eqResponseAt(double freqHz) const;
    Q_INVOKABLE void searchAutoEqAsync(const QString& query);
    Q_INVOKABLE void applyAutoEqAsync(const QString& id, const QString& rawUrl, const QString& name);

    // Integrations
    Q_INVOKABLE void setDiscordConfig(bool enabled, const QString& clientId);
    Q_INVOKABLE void setLastfmEnabled(bool enabled);
    Q_INVOKABLE void loginLastfmAsync(const QString& apiKey, const QString& secret, const QString& user, const QString& pass);

    // Lyrics & LRCLIB
    Q_INVOKABLE void adjustLyricOffset(double deltaSec);
    Q_INVOKABLE void searchLrclibAsync(const QString& title, const QString& artist);
    Q_INVOKABLE void selectLrclibCandidate(const QString& syncedLyrics, const QString& plainLyrics);

    // KAIRO Connect LAN
    Q_INVOKABLE void regeneratePin();
    Q_INVOKABLE void revokeTrustedDevice(const QString& deviceId);
    Q_INVOKABLE void selectLocalDevice();
    Q_INVOKABLE void connectPeer(const QString& deviceId);
    Q_INVOKABLE void pairPeerWithPin(const QString& deviceId, const QString& pin);
    Q_INVOKABLE void connectManualIp(const QString& ip);
    Q_INVOKABLE void savePeer(const QString& deviceId);
    Q_INVOKABLE void forgetPeer(const QString& deviceId);
    Q_INVOKABLE void handoffPush();
    Q_INVOKABLE void handoffPull();
    Q_INVOKABLE void syncCollectionsWithPeer();
    Q_INVOKABLE void browsePeerLibrary(const QString& deviceId, const QString& query = QString());
    Q_INVOKABLE void closeRemoteLibrary();
    Q_INVOKABLE void streamRemoteTrackLocally(const QString& peerId, const QString& trackId,
                                              const QString& title, const QString& artist,
                                              const QString& album, const QString& extension);
    Q_INVOKABLE void downloadRemoteTrack(const QString& peerId, const QString& trackId,
                                         const QString& title, const QString& artist,
                                         const QString& extension, const QString& fileName);
    Q_INVOKABLE void bulkDownloadMissingRemoteTracks();
    Q_INVOKABLE void cancelBulkDownload();

    // Auto-Updater
    Q_INVOKABLE void checkForUpdates();
    Q_INVOKABLE void downloadAndInstallUpdate();

    // Repositories
    Q_INVOKABLE void searchArchiveLosslessAsync(const QString& query);
    Q_INVOKABLE void fetchCustomRepoAsync(const QString& url);
    Q_INVOKABLE void fetchSubsonicAsync(const QString& url, const QString& user, const QString& pass, const QString& query);
    Q_INVOKABLE void fetchWebdavAsync(const QString& url, const QString& user, const QString& pass);
    Q_INVOKABLE void downloadRepoTrackAsync(const QString& url, const QString& fileName, const QString& authHeader);

    Q_INVOKABLE static QString formatTime(double seconds);

signals:
    void stateChanged();
    void trackChanged();
    void progressChanged();
    void livePositionChanged();
    void lyricsChanged();
    void liveLyricPosChanged();
    void lyricsAnimActiveChanged();
    void libraryStatsChanged();
    void filterChanged();
    void prefsChanged();
    void eqChanged();
    void uiPrefsChanged();
    void connectChanged();
    void remoteLibraryChanged();
    void updateChanged();
    void radioChanged();
    void discoveryChanged();
    void metersChanged();
    void telegramChanged();
    void toastMessage(const QString& message);
    void autoEqResultsReady(const QVariantList& results);
    void lrclibResultsReady(const QVariantList& results);
    void repoResultsReady(const QVariantList& results);
    void pairingRequired(const QString& deviceId, const QString& deviceName);

private:
    void onTick();
    void onLyricClockTick();
    void updateLyricTimerState();
    void syncLyricClock(double posSec, bool playing);
    void rebuildTrackModel();
    void rebuildLibraryGroups();
    void rebuildQueueModel();
    void refreshPrefsAndEq();
    void refreshConnectState();
    void syncUpdateState();
    void loadDesignConfig();
    void saveDesignConfig() const;
    void loadTelegramConfig();
    void saveTelegramConfig() const;
    void restartTelegramBotThread();
    void updateActiveLyric(double posSec);
    std::vector<hifi::native::TrackRecord> filterTracksBy(const QString& kind, const QString& value) const;
    std::unordered_set<std::string> currentFavoritesSet() const;

    std::unique_ptr<hifi::native::AppBackend> backend_;
    std::unique_ptr<KairoArtCache> artCache_;
    std::unique_ptr<KairoNetArtCache> netArtCache_;

    TrackListModel* tracksModel_ = nullptr;
    TrackListModel* queueModel_ = nullptr;
    LyricsListModel* lyricsModel_ = nullptr;
    DeviceListModel* devicesModel_ = nullptr;

    QTimer pollTimer_;
    QTimer lyricClockTimer_;
    QElapsedTimer lyricAnchorClock_;
    double lyricAnchorPosMs_ = 0.0;
    double liveLyricPosMs_ = 0.0;
    bool lyricsAnimActive_ = false;
    bool lyricClockRunning_ = false;
    uint64_t lastLibraryVersion_ = 0;
    std::string lastLyricsKey_;
    std::string lastLyricsSource_;
    size_t lastLyricsCount_ = 0;
    int lastQueueSize_ = -1;
    std::string lastQueueHeadId_;
    int lastConnectTick_ = 0;
    bool backendUsingPort_ = false;

    bool isPlaying_ = false;
    bool isPaused_ = false;
    bool isDsd_ = false;
    bool isBitPerfect_ = false;
    bool isExclusive_ = false;
    bool isFavorite_ = false;
    bool eqEnabled_ = false;
    bool muted_ = false;
    bool lyricsSynced_ = false;
    bool lyricsLoading_ = false;
    bool scanning_ = false;
    bool benchHoldTrack_ = false;

    QString currentTrackId_;
    bool currentHasArt_ = false;
    QString title_ = "KAIRO";
    QString artist_ = "Bit-Perfect Ready";
    QString album_;
    QString formatLabel_;
    QString transportLabel_ = "WASAPI Exclusive";
    QString qualityBadge_;
    QString dacName_ = "System Default";
    QString selectedDeviceId_ = "default";
    QString selectedDeviceName_;
    int selectedOutputMode_ = 0;
    int outputRateHz_ = 0;
    int outputBits_ = 0;
    QString volumeMode_ = "HW";
    quint64 callbacks_ = 0;
    quint32 underruns_ = 0;

    QString shuffleMode_ = "OFF";
    QString repeatMode_ = "OFF";
    QString srcNodeText_ = "IDLE";
    QString dspNodeText_ = "BYPASS";
    QString outNodeText_ = "AUTO";
    QString modeTagText_ = "STANDBY";
    QString scanProgress_;
    QString activeView_ = "home";
    QString searchQuery_;
    QString sortMode_ = "DEFAULT";
    QString drilldownTitle_;
    QString drilldownKind_;
    QString drilldownValue_;

    bool gaplessEnabled_ = true;
    bool dsdPcmForced_ = false;
    bool smartRewindEnabled_ = true;
    QString replayGainMode_ = "OFF";
    QString crossfeedMode_ = "OFF";
    QString resampleMode_ = "NATIVE";
    QString pcmToDsdMode_ = "OFF";
    int sleepTimerRemainingSec_ = 0;
    bool sleepTimerEndOfTrack_ = false;

    double eqPreampDb_ = 0.0;
    QString eqPresetName_ = "Flat (Bit-Perfect)";
    QVariantList eqBands_;
    int eqRevision_ = 0;

    bool discordEnabled_ = false;
    bool discordConnected_ = false;
    QString discordClientId_;
    bool lastfmEnabled_ = false;
    bool lastfmAuthenticated_ = false;
    QString lastfmUsername_;
    QString lastfmApiKey_;
    int lastfmScrobbleCount_ = 0;
    QVariantMap hotkeys_;

    QString localIp_;
    QString localDeviceName_;
    QString connectPin_;
    bool controllingRemote_ = false;
    QString activeRemoteName_;
    QVariantList peers_;
    QVariantList savedPeers_;
    QVariantList trustedDevices_;

    QString browsedPeerId_;
    QString browsedPeerName_;
    QVariantList remoteLibrary_;
    bool remoteLibraryLoading_ = false;
    QString remoteStreamingTrackId_;
    QVariantMap remoteDownloadStates_;
    bool bulkSyncActive_ = false;
    QString bulkSyncStatus_;
    std::atomic<bool> bulkCancel_{false};

    QVariantMap updateState_;

    QVariantList recentAlbums_;
    QVariantList hiResAlbums_;
    QVariantList favoriteTracksList_;
    QVariantList topGenres_;
    QVariantList allAlbums_;
    QVariantList allArtists_;
    QVariantList allGenres_;
    QVariantList allComposers_;
    QVariantList savedFolders_;
    QVariantList playlists_;
    QVariantList gearProfiles_;

    int volumePercent_ = 100;
    double positionSec_ = 0.0;
    double livePositionSec_ = 0.0;
    double durationSec_ = 0.0;
    double lyricOffsetSec_ = 0.0;
    int activeLyricIndex_ = -1;
    std::vector<hifi::native::LyricLineItem> cachedLyrics_;

    int totalTracks_ = 0;
    int hiResCount_ = 0;
    int dsdCount_ = 0;
    int favoriteCount_ = 0;

    QColor accent1_{112, 130, 158};
    QColor accent2_{68, 84, 112};
    QColor vibrantAccent_{242, 107, 58};
    double artworkLuminance_ = 0.08;
    QVariantMap designConfig_;
    QString iconFontFamily_ = QStringLiteral("KairoSymbolsRounded");
    QString language_ = "es";
    bool dynamicAccent_ = false;
    QString lyricsStyle_ = "dynamic";
    bool showObi_ = false;
    bool songsGridMode_ = false;

    bool isLiveRadio_ = false;
    QString activeRadioName_;
    QString activeRadioCountry_;
    QString activeRadioCodec_;
    int activeRadioBitrate_ = 0;
    QString activeRadioFavicon_;
    int activeRadioIndex_ = -1;
    QVariantList radioStations_;
    QVariantList radioFavorites_;
    bool radioLoading_ = false;

    QVariantList discoveryTracks_;
    bool discoveryLoading_ = false;
    QString discoveryGenre_;
    QString discoveryError_;

    double meterRmsL_ = 0.0;
    double meterRmsR_ = 0.0;
    double meterPeakL_ = 0.0;
    double meterPeakR_ = 0.0;
    double meterPhaseCorr_ = 1.0;
    QString meterDbL_ = QStringLiteral("-∞ dB");
    QString meterDbR_ = QStringLiteral("-∞ dB");

    bool telegramBotEnabled_ = false;
    QString telegramBotToken_;
    QString telegramBotStatus_ = "Desactivado";
    QVariantList telegramSavedBots_;
    bool tdlibAvailable_ = false;
    std::atomic<bool> tgStopFlag_{false};
    std::thread tgBotThread_;
    QSet<QString> localTitleArtistKeys_;
};

} // namespace kairo::qt
