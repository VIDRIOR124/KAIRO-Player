#include "kairo_qt_bridge.h"
#include "kairo_art_provider.h"
#include "kairo_blurred_text_item.h"
#include "kairo_waveform_item.h"

#ifdef _WIN32
#ifndef NOMINMAX
#define NOMINMAX
#endif
#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#include <windows.h>
#include <dwmapi.h>
#include <mmsystem.h>
#include <objbase.h>
#include <psapi.h>
#endif

#include <QCoreApplication>
#include <QDir>
#include <QElapsedTimer>
#include <QFile>
#include <QFontDatabase>
#include <QGuiApplication>
#include <QPixmapCache>
#include <QQmlApplicationEngine>
#include <QQmlContext>
#include <QQuickStyle>
#include <QQuickWindow>
#include <QScreen>
#include <QSurfaceFormat>
#include <QTextStream>
#include <QDateTime>
#include <QMutex>
#include <QQuickItem>
#include <QTimer>
#include <cmath>
#include <functional>
#include <memory>
#include <vector>

namespace {

QQuickItem* findQuickItemByName(QQuickItem* item, const QString& name) {
    if (!item) return nullptr;
    if (item->objectName() == name) return item;
    for (QQuickItem* child : item->childItems()) {
        if (auto* hit = findQuickItemByName(child, name)) return hit;
    }
    return nullptr;
}

QMutex g_logMutex;

void qtDiagMessageHandler(QtMsgType type, const QMessageLogContext&, const QString& msg) {
    QMutexLocker lk(&g_logMutex);
    const QString logPath = QCoreApplication::applicationDirPath() + "/qt_diag.log";
    QFile f(logPath);
    if (f.open(QIODevice::Append | QIODevice::Text)) {
        QTextStream ts(&f);
        const char* tag = "INFO";
        if (type == QtWarningMsg) tag = "WARN";
        else if (type == QtCriticalMsg) tag = "CRIT";
        else if (type == QtFatalMsg) tag = "FATAL";
        ts << QDateTime::currentDateTime().toString("hh:mm:ss.zzz")
           << " [" << tag << "] " << msg << "\n";
    }
}

void enableDarkTitlebar(QObject* rootObj) {
#ifdef _WIN32
    auto* win = qobject_cast<QQuickWindow*>(rootObj);
    if (!win) return;
    HWND hwnd = reinterpret_cast<HWND>(win->winId());
    if (!hwnd) return;
    BOOL useDark = TRUE;
    // DWMWA_USE_IMMERSIVE_DARK_MODE = 20
    DwmSetWindowAttribute(hwnd, 20, &useDark, sizeof(useDark));
    // Caption color matching #0d0e11 (COLORREF = 0x00BBGGRR)
    COLORREF cap = RGB(13, 14, 17);
    DwmSetWindowAttribute(hwnd, 35, &cap, sizeof(cap));
#else
    (void)rootObj;
#endif
}

} // namespace

int main(int argc, char* argv[]) {
#ifdef _WIN32
    CoInitializeEx(nullptr, COINIT_APARTMENTTHREADED);
    timeBeginPeriod(1);
#endif
    qputenv("QSG_RENDER_LOOP", "threaded");
    QQuickWindow::setGraphicsApi(QSGRendererInterface::Direct3D11);
    {
        QSurfaceFormat fmt = QSurfaceFormat::defaultFormat();
        fmt.setSwapInterval(1);
        QSurfaceFormat::setDefaultFormat(fmt);
    }
    qInstallMessageHandler(qtDiagMessageHandler);

    QGuiApplication app(argc, argv);
    app.setApplicationName("KAIRO Player");
    app.setOrganizationName("KAIRO");
    QQuickStyle::setStyle("Basic");
    QPixmapCache::setCacheLimit(12288); // 12 MiB cap on Qt's internal image cache

    // Register all 16 embedded fonts from Android parity set
    const QStringList fontPaths = {
        QStringLiteral(":/fonts/fonts/ibm_plex_sans_regular.ttf"),
        QStringLiteral(":/fonts/fonts/ibm_plex_sans_semibold.ttf"),
        QStringLiteral(":/fonts/fonts/ibm_plex_sans_bold.ttf"),
        QStringLiteral(":/fonts/fonts/poppins_regular.ttf"),
        QStringLiteral(":/fonts/fonts/poppins_semibold.ttf"),
        QStringLiteral(":/fonts/fonts/poppins_bold.ttf"),
        QStringLiteral(":/fonts/fonts/pt_serif_regular.ttf"),
        QStringLiteral(":/fonts/fonts/pt_serif_bold.ttf"),
        QStringLiteral(":/fonts/fonts/jetbrains_mono_medium.ttf"),
        QStringLiteral(":/fonts/fonts/chakra_petch_regular.ttf"),
        QStringLiteral(":/fonts/fonts/chakra_petch_bold.ttf"),
        QStringLiteral(":/fonts/fonts/russo_one_regular.ttf"),
        QStringLiteral(":/fonts/fonts/silkscreen_regular.ttf"),
        QStringLiteral(":/fonts/fonts/silkscreen_bold.ttf"),
        QStringLiteral(":/fonts/fonts/press_start_2p_regular.ttf"),
        QStringLiteral(":/fonts/fonts/vt323_regular.ttf")
    };
    for (const auto& fp : fontPaths) {
        QFontDatabase::addApplicationFont(fp);
    }
    const int symId = QFontDatabase::addApplicationFont(QStringLiteral(":/fonts/fonts/kairo_symbols_rounded.ttf"));
    QString iconFamily = QStringLiteral("KairoSymbolsRounded");
    if (symId >= 0) {
        const QStringList fams = QFontDatabase::applicationFontFamilies(symId);
        if (!fams.isEmpty()) iconFamily = fams.first();
    }

    // Truncate diagnostic log per launch
    {
        QFile f(QCoreApplication::applicationDirPath() + "/qt_diag.log");
        f.open(QIODevice::WriteOnly | QIODevice::Truncate | QIODevice::Text);
    }

    kairo::qt::KairoQtBridge bridge;
    bridge.setIconFontFamily(iconFamily);
    bridge.start();

    kairo::qt::KairoWaveformItem::setSampleProvider([&bridge]() {
        return bridge.sampleWaveform();
    });
    qmlRegisterType<kairo::qt::KairoWaveformItem>("Kairo", 1, 0, "KairoWaveform");
    qmlRegisterType<kairo::qt::KairoBlurredTextItem>("Kairo", 1, 0, "KairoBlurredText");

    QQmlApplicationEngine engine;
    engine.addImageProvider(QStringLiteral("kairo-art"), new kairo::qt::KairoArtProvider(bridge.artCache()));
    engine.addImageProvider(QStringLiteral("kairo-blur"), new kairo::qt::KairoBlurProvider(bridge.artCache()));
    engine.addImageProvider(QStringLiteral("kairo-net"), new kairo::qt::KairoNetImageProvider(bridge.netArtCache()));
    engine.rootContext()->setContextProperty(QStringLiteral("kairo"), &bridge);

    QObject::connect(&app, &QCoreApplication::aboutToQuit, [&bridge]() {
        bridge.stop();
    });

    const QUrl url(QStringLiteral("qrc:/qml/Main.qml"));
    QObject::connect(&engine, &QQmlApplicationEngine::objectCreationFailed, &app,
                     []() { QCoreApplication::exit(-1); }, Qt::QueuedConnection);
    engine.load(url);

    if (!engine.rootObjects().isEmpty()) {
        auto* rootObj = engine.rootObjects().constFirst();
        enableDarkTitlebar(rootObj);
        if (auto* rw = qobject_cast<QQuickWindow*>(rootObj)) {
            QObject::connect(rw, &QWindow::visibilityChanged, rw, [&bridge](QWindow::Visibility v) {
                if (v == QWindow::Minimized) bridge.trimMemoryOnMinimize();
            });
        }
    }

    // Optional visual verification flag: --capture-views <dir>
    const QStringList args = app.arguments();
    const int benchIdx = args.indexOf(QStringLiteral("--bench-waveform"));
    if (benchIdx >= 0 && benchIdx + 1 < args.size() && !engine.rootObjects().isEmpty()) {
        const QString outDir = args.at(benchIdx + 1);
        QDir().mkpath(outDir);
        // Synthetic lively audio wave so benchmark animates at real 30 FPS without touching user's DAC!
        auto synthT = std::make_shared<double>(0.0);
        kairo::qt::KairoWaveformItem::setSampleProvider([synthT]() {
            *synthT += 0.14;
            std::array<float, 64> arr{};
            for (int i = 0; i < 64; ++i) {
                const double t = *synthT;
                const double s = std::sin(i * 0.26 + t) * 0.14
                               + std::sin(i * 0.54 - t * 1.4) * 0.09
                               + std::cos(i * 0.14 + t * 0.5) * 0.06;
                arr[static_cast<size_t>(i)] = static_cast<float>(s);
            }
            return arr;
        });
        auto* win = qobject_cast<QQuickWindow*>(engine.rootObjects().constFirst());
        if (win) {
            win->showMaximized();
            win->setProperty("nowPlayingOpen", true);
            QTimer::singleShot(1400, win, [win, &bridge, outDir]() {
                const auto allAlbums = bridge.allAlbums();
                QString pickId;
                QString pickName;
                auto findBySubstr = [&](const QString& needle) {
                    for (const auto& v : allAlbums) {
                        const QVariantMap m = v.toMap();
                        const QString tid = m.value(QStringLiteral("trackId")).toString();
                        const QString alb = m.value(QStringLiteral("album")).toString();
                        const QString ttl = m.value(QStringLiteral("title")).toString();
                        if (!tid.isEmpty() && (alb.contains(needle, Qt::CaseInsensitive) || ttl.contains(needle, Qt::CaseInsensitive))) {
                            pickId = tid;
                            pickName = alb.isEmpty() ? ttl : alb;
                            return true;
                        }
                    }
                    return false;
                };
                if (!findBySubstr(QStringLiteral("Flower")) &&
                    !findBySubstr(QStringLiteral("Back In Black")) &&
                    !findBySubstr(QStringLiteral("Flock"))) {
                    if (!allAlbums.isEmpty()) {
                        const QVariantMap m = allAlbums.first().toMap();
                        pickId = m.value(QStringLiteral("trackId")).toString();
                        pickName = m.value(QStringLiteral("album")).toString();
                    }
                }
                // Trigger REAL async lyrics lookup (cache/local .lrc/LRCLIB) without touching the DAC!
                if (!pickId.isEmpty()) {
                    bridge.triggerRealLyricsForBench(pickId);
                }

                QFile bf(outDir + "/bench_info.txt");
                bf.open(QIODevice::WriteOnly | QIODevice::Truncate | QIODevice::Text);
                QTextStream bs(&bf);
                bs << "albums=" << allAlbums.size() << " pickId=" << pickId << " pickName=" << pickName << "\n";
                if (auto* ci = win->contentItem()) {
                    auto* wf = findQuickItemByName(ci, QStringLiteral("npWaveform"));
                    bs << "c1=" << bridge.accent1().name() << " c2=" << bridge.accent2().name()
                       << " vib=" << bridge.effectiveAccent().name()
                       << " wfPresent=" << (wf != nullptr) << "\n";
                }
            });
            auto frameCounter = std::make_shared<int>(0);
            auto fpsTimer = std::make_shared<QElapsedTimer>();
            QTimer::singleShot(3900, win, [win, &bridge, outDir, frameCounter, fpsTimer]() {
                const auto& lyrItems = bridge.lyrics()->items();
                const int lyrCount = static_cast<int>(lyrItems.size());
                const bool lyrSynced = bridge.lyricsSynced();
                const bool lyrLoading = bridge.lyricsLoading();
                const qreal screenHz = win->screen() ? win->screen()->refreshRate() : 0.0;
                double sungStartSec = 24.2;
                for (const auto& it : lyrItems) {
                    if (!it.isBreak && !it.text.isEmpty() && it.t > 2000) {
                        sungStartSec = (it.t + 550) / 1000.0;
                        break;
                    }
                }
                QFile bf(outDir + "/bench_info.txt");
                if (bf.open(QIODevice::Append | QIODevice::Text)) {
                    QTextStream bs(&bf);
                    bs << "autoLyrics count=" << lyrCount << " synced=" << lyrSynced << " loading=" << lyrLoading
                       << " screenRefreshHz=" << screenHz << " sungStartSec=" << QString::number(sungStartSec, 'f', 2) << "\n";
                }
                if (lyrCount == 0) {
                    bridge.loadDemoLyricsForBench({
                        {4200, "Walking down the avenue under neon skies"},
                        {8400, "Echoes fading softly as the midnight flies"},
                        {12600, "Colors bleeding brightly through the silent night"},
                        {17000, "Every single chord becomes a beam of light"},
                        {21400, "Stay a little longer while the speakers breathe"},
                        {25800, "Lost inside the rhythm that we never leave"},
                        {30200, "Turning up the silence till the morning breaks"},
                        {34600, "Every wave of sound is everything it takes"},
                        {39000, "High above the city where the signals shine"}
                    }, 10.2, 240.0);
                } else {
                    bridge.startBenchPlaybackAt(sungStartSec);
                }
                // Count real frameSwapped events over 4s with NO grabWindow() interference!
                *frameCounter = 0;
                fpsTimer->start();
                auto conn = std::make_shared<QMetaObject::Connection>();
                *conn = QObject::connect(win, &QQuickWindow::frameSwapped, win, [frameCounter]() {
                    ++(*frameCounter);
                }, Qt::DirectConnection);
                QTimer::singleShot(4000, win, [win, conn, frameCounter, fpsTimer, outDir]() {
                    QObject::disconnect(*conn);
                    const double secs = std::max(0.001, fpsTimer->nsecsElapsed() * 1e-9);
                    const double fps = (*frameCounter) / secs;
                    QFile bf(outDir + "/bench_info.txt");
                    if (bf.open(QIODevice::Append | QIODevice::Text)) {
                        QTextStream bs(&bf);
                        bs << "measuredFps=" << QString::number(fps, 'f', 1) << " frames=" << *frameCounter
                           << " elapsedSec=" << QString::number(secs, 'f', 2) << "\n";
                    }
                    // Capture AFTER clean FPS window finishes!
                    win->grabWindow().save(outDir + "/qt_np_singing_words.png");
                    win->grabWindow().save(outDir + "/qt_np_flower_compare.png");
                    QCoreApplication::quit();
                });
            });
        }
    }

    const int matIdx = args.indexOf(QStringLiteral("--capture-matrix"));
    if (matIdx >= 0 && matIdx + 1 < args.size() && !engine.rootObjects().isEmpty()) {
        const QString outDir = args.at(matIdx + 1);
        QDir().mkpath(outDir);
        auto* win = qobject_cast<QQuickWindow*>(engine.rootObjects().constFirst());
        if (win) {
            const QVariantMap savedDesign = bridge.designConfig();
            const QString savedLang = bridge.language();
            win->setProperty("showcaseOpen", true);
            const QStringList archs = {
                QStringLiteral("kairo_expressive"),
                QStringLiteral("kairo_glass"),
                QStringLiteral("kairo_studio"),
                QStringLiteral("kairo_amoled")
            };
            const QStringList shortNames = {
                QStringLiteral("expressive"),
                QStringLiteral("glass"),
                QStringLiteral("studio"),
                QStringLiteral("amoled")
            };
            const QStringList langs = { QStringLiteral("es"), QStringLiteral("en") };
            struct Step { QString arch; QString sname; QString lang; };
            auto steps = std::make_shared<std::vector<Step>>();
            for (int a = 0; a < archs.size(); ++a) {
                for (const auto& lg : langs) steps->push_back({archs[a], shortNames[a], lg});
            }
            auto runStep = std::make_shared<std::function<void(size_t)>>();
            *runStep = [win, &bridge, outDir, savedDesign, savedLang, steps, runStep](size_t idx) {
                if (idx >= steps->size()) {
                    bridge.setLanguage(savedLang);
                    bridge.updateDesign(savedDesign);
                    QCoreApplication::quit();
                    return;
                }
                const auto& st = (*steps)[idx];
                bridge.setLanguage(st.lang);
                bridge.applyStyleArchitecture(st.arch);
                if (st.arch == QLatin1String("kairo_glass")) {
                    bridge.updateDesign({{QStringLiteral("glassLevel"), QStringLiteral("frosted")}});
                }
                win->requestUpdate();
                QTimer::singleShot(420, win, [win, outDir, st, idx, runStep]() {
                    win->grabWindow().save(outDir + "/matrix_" + st.sname + "_" + st.lang + ".png");
                    (*runStep)(idx + 1);
                });
            };
            QTimer::singleShot(1400, win, [runStep]() { (*runStep)(0); });
        }
    }

    const int capIdx = args.indexOf(QStringLiteral("--capture-views"));
    if (capIdx >= 0 && capIdx + 1 < args.size() && !engine.rootObjects().isEmpty()) {
        const QString outDir = args.at(capIdx + 1);
        QDir().mkpath(outDir);
        auto* win = qobject_cast<QQuickWindow*>(engine.rootObjects().constFirst());
        if (win) {
            auto writeMemReport = [outDir](const QString& label) {
#ifdef _WIN32
                PROCESS_MEMORY_COUNTERS_EX pmc{};
                pmc.cb = sizeof(pmc);
                if (K32GetProcessMemoryInfo(GetCurrentProcess(), reinterpret_cast<PROCESS_MEMORY_COUNTERS*>(&pmc), sizeof(pmc))) {
                    QFile f(outDir + "/mem_report.txt");
                    if (f.open(QIODevice::Append | QIODevice::Text)) {
                        QTextStream ts(&f);
                        ts << label
                           << " workingSetMB=" << QString::number(pmc.WorkingSetSize / (1024.0 * 1024.0), 'f', 1)
                           << " privateMB=" << QString::number(pmc.PrivateUsage / (1024.0 * 1024.0), 'f', 1)
                           << "\n";
                    }
                }
#else
                (void)label;
#endif
            };
            {
                QFile f(outDir + "/mem_report.txt");
                f.open(QIODevice::WriteOnly | QIODevice::Truncate | QIODevice::Text);
            }
            const QVariantMap savedDesign = bridge.designConfig();
            QTimer::singleShot(1800, win, [win, &bridge, outDir, savedDesign, writeMemReport]() {
                bridge.applyDesignPreset(QStringLiteral("kairo_studio"));
                QTimer::singleShot(300, win, [win, &bridge, outDir, savedDesign, writeMemReport]() {
                    win->grabWindow().save(outDir + "/qt_home.png");
                    writeMemReport(QStringLiteral("home"));
                    bridge.setFilter(QStringLiteral("songs"), QString());
                    QTimer::singleShot(500, win, [win, &bridge, outDir, savedDesign, writeMemReport]() {
                        win->grabWindow().save(outDir + "/qt_songs.png");
                        writeMemReport(QStringLiteral("songs"));
                        bridge.setFilter(QStringLiteral("radio"), QString());
                        QTimer::singleShot(2600, win, [win, &bridge, outDir, savedDesign, writeMemReport]() {
                            win->grabWindow().save(outDir + "/qt_radio.png");
                            writeMemReport(QStringLiteral("radio"));
                            bridge.setFilter(QStringLiteral("network"), QString());
                            QTimer::singleShot(2600, win, [win, &bridge, outDir, savedDesign, writeMemReport]() {
                                win->grabWindow().save(outDir + "/qt_network.png");
                                writeMemReport(QStringLiteral("network"));
                                bridge.setFilter(QStringLiteral("connect"), QString());
                                QTimer::singleShot(500, win, [win, &bridge, outDir, savedDesign, writeMemReport]() {
                                    win->grabWindow().save(outDir + "/qt_connect.png");
                                    bridge.setFilter(QStringLiteral("dac"), QString());
                                    QTimer::singleShot(450, win, [win, &bridge, outDir, savedDesign, writeMemReport]() {
                                        win->grabWindow().save(outDir + "/qt_dac.png");
                                        bridge.setFilter(QStringLiteral("eq"), QString());
                                        QTimer::singleShot(450, win, [win, &bridge, outDir, savedDesign, writeMemReport]() {
                                            win->grabWindow().save(outDir + "/qt_eq.png");
                                            writeMemReport(QStringLiteral("eq"));
                                            bridge.setFilter(QStringLiteral("design"), QString());
                                            QTimer::singleShot(450, win, [win, &bridge, outDir, savedDesign, writeMemReport]() {
                                                win->grabWindow().save(outDir + "/qt_design.png");
                                                writeMemReport(QStringLiteral("design"));
                                                win->setProperty("settingsOpen", true);
                                                win->requestUpdate();
                                                QTimer::singleShot(450, win, [win, &bridge, outDir, savedDesign, writeMemReport]() {
                                                    win->grabWindow().save(outDir + "/qt_settings.png");
                                                    writeMemReport(QStringLiteral("settings"));
                                                    win->setProperty("settingsOpen", false);
                                                    // Test zero-compiler hardware mipmap frosted glass on Home
                                                    bridge.applyDesignPreset(QStringLiteral("liquid_crystal"));
                                                    bridge.setFilter(QStringLiteral("home"), QString());
                                                    win->requestUpdate();
                                                    QTimer::singleShot(700, win, [win, &bridge, outDir, savedDesign, writeMemReport]() {
                                                        win->grabWindow().save(outDir + "/qt_glass_home.png");
                                                        writeMemReport(QStringLiteral("glass_home"));
                                                        // Fetch real lyrics once and wait before snapping to active sung word
                                                        const auto albums = bridge.allAlbums();
                                                        if (!albums.isEmpty()) {
                                                            bridge.triggerRealLyricsForBench(albums.first().toMap().value(QStringLiteral("trackId")).toString());
                                                        }
                                                        bridge.applyDesignPreset(QStringLiteral("kairo_studio"));
                                                        win->setProperty("nowPlayingOpen", true);
                                                        win->requestUpdate();
                                                        QTimer::singleShot(1600, win, [win, &bridge, outDir, savedDesign, writeMemReport]() {
                                                            double sungSec = 32.4;
                                                            for (const auto& it : bridge.lyrics()->items()) {
                                                                if (!it.isBreak && !it.text.isEmpty() && it.t > 2000) {
                                                                    sungSec = (it.t + 650) / 1000.0;
                                                                    break;
                                                                }
                                                            }
                                                            if (bridge.lyrics()->items().empty()) {
                                                                bridge.loadDemoLyricsForBench({
                                                                    {4200, "Walking down the avenue under neon skies"},
                                                                    {8400, "Echoes fading softly as the midnight flies"},
                                                                    {12600, "Colors bleeding brightly through the silent night"},
                                                                    {17000, "Every single chord becomes a beam of light"}
                                                                }, 13.4, 210.0);
                                                            } else {
                                                                bridge.startBenchPlaybackAt(sungSec);
                                                            }
                                                            win->requestUpdate();
                                                            QTimer::singleShot(700, win, [win, &bridge, outDir, savedDesign, writeMemReport]() {
                                                                win->grabWindow().save(outDir + "/qt_np_lyrics.png");
                                                                writeMemReport(QStringLiteral("np_lyrics"));
                                                                bridge.applyDesignPreset(QStringLiteral("glass_vinyl"));
                                                                win->requestUpdate();
                                                                QTimer::singleShot(700, win, [win, &bridge, outDir, savedDesign, writeMemReport]() {
                                                                    win->grabWindow().save(outDir + "/qt_np_vinyl.png");
                                                                    bridge.applyDesignPreset(QStringLiteral("analog_tape"));
                                                                    win->requestUpdate();
                                                                    QTimer::singleShot(700, win, [win, &bridge, outDir, savedDesign, writeMemReport]() {
                                                                        win->grabWindow().save(outDir + "/qt_np_cassette.png");
                                                                        bridge.updateDesign(savedDesign);
                                                                        bridge.trimMemoryOnMinimize();
                                                                        writeMemReport(QStringLiteral("after_trim"));
                                                                        QCoreApplication::quit();
                                                                    });
                                                                });
                                                            });
                                                        });
                                                    });
                                                });
                                            });
                                        });
                                    });
                                });
                            });
                        });
                    });
                });
            });
        }
    }

    const int rc = app.exec();
#ifdef _WIN32
    timeEndPeriod(1);
    CoUninitialize();
#endif
    return rc;
}
