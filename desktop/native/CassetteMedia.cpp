// CassetteMedia.exe — a small helper that connects Cassette for Windows to Windows' own media controls
// (the media card next to the volume flyout, the lock screen, keyboard and Bluetooth headset buttons)
// and asks the Microsoft Store for a rating. Cassette talks to it over stdin / stdout, one line per message,
// UTF-8, fields separated by tabs. The helper exits when Cassette closes its stdin.
//
//   in:  meta <title> <artist> <album> <type: music|video> <artwork path or empty>
//        state <playing|paused|stopped|closed>
//        caps <prev 0|1> <next 0|1>
//        rate <main window handle, decimal>
//   out: ready | play | pause | stop | next | previous | rated <ok|cancel|error>
//
// Built in CI with MSVC and C++/WinRT (from the Windows SDK):
//   cl /nologo /std:c++20 /EHsc /O2 /MT CassetteMedia.cpp CassetteMedia.res /link windowsapp.lib user32.lib /SUBSYSTEM:WINDOWS /ENTRY:mainCRTStartup

#include <unknwn.h>
#include <windows.h>
#include <shobjidl.h>
#include <cstdlib>
#include <iostream>
#include <mutex>
#include <sstream>
#include <string>
#include <thread>
#include <vector>
#include <winrt/Windows.Foundation.h>
#include <winrt/Windows.Media.h>
#include <winrt/Windows.Media.Playback.h>
#include <winrt/Windows.Services.Store.h>
#include <winrt/Windows.Storage.h>
#include <winrt/Windows.Storage.Streams.h>

using namespace winrt;
using namespace Windows::Media;
using namespace Windows::Media::Playback;
using namespace Windows::Storage;
using namespace Windows::Storage::Streams;

static std::mutex outLock;

static void say(const std::string& s) {
    std::lock_guard<std::mutex> g(outLock);
    DWORD written = 0;
    std::string line = s + "\n";
    WriteFile(GetStdHandle(STD_OUTPUT_HANDLE), line.data(), (DWORD)line.size(), &written, nullptr);
}

static std::vector<std::string> split(const std::string& s) {
    std::vector<std::string> out;
    std::string cur;
    for (char c : s) {
        if (c == '\t') { out.push_back(cur); cur.clear(); }
        else if (c != '\r') cur += c;
    }
    out.push_back(cur);
    return out;
}

static bool readLine(std::string& line) {
    line.clear();
    HANDLE in = GetStdHandle(STD_INPUT_HANDLE);
    char c; DWORD n = 0;
    while (true) {
        if (!ReadFile(in, &c, 1, &n, nullptr) || n == 0) return !line.empty();
        if (c == '\n') return true;
        line += c;
    }
}

int main() {
    init_apartment(apartment_type::multi_threaded);
    MediaPlayer player{ nullptr };
    SystemMediaTransportControls smtc{ nullptr };
    try {
        player = MediaPlayer();
        player.CommandManager().IsEnabled(false); // we drive the controls ourselves
        smtc = player.SystemMediaTransportControls();
        smtc.IsEnabled(true);
        smtc.IsPlayEnabled(true);
        smtc.IsPauseEnabled(true);
        smtc.IsStopEnabled(true);
        smtc.IsNextEnabled(true);
        smtc.IsPreviousEnabled(true);
        smtc.ButtonPressed([](SystemMediaTransportControls const&, SystemMediaTransportControlsButtonPressedEventArgs const& a) {
            switch (a.Button()) {
                case SystemMediaTransportControlsButton::Play: say("play"); break;
                case SystemMediaTransportControlsButton::Pause: say("pause"); break;
                case SystemMediaTransportControlsButton::Stop: say("stop"); break;
                case SystemMediaTransportControlsButton::Next: say("next"); break;
                case SystemMediaTransportControlsButton::Previous: say("previous"); break;
                default: break;
            }
        });
        say("ready");
    } catch (...) {
        say("nosmtc"); // still useful for the Store rating
    }

    std::string line;
    while (readLine(line)) {
        auto f = split(line);
        if (f.empty()) continue;
        const std::string& cmd = f[0];
        try {
            if (cmd == "quit") break;
            if (cmd == "meta" && smtc && f.size() >= 6) {
                auto u = smtc.DisplayUpdater();
                u.ClearAll();
                if (f[4] == "video") {
                    u.Type(MediaPlaybackType::Video);
                    u.VideoProperties().Title(to_hstring(f[1]));
                    u.VideoProperties().Subtitle(to_hstring(f[2]));
                } else {
                    u.Type(MediaPlaybackType::Music);
                    u.MusicProperties().Title(to_hstring(f[1]));
                    u.MusicProperties().Artist(to_hstring(f[2]));
                    u.MusicProperties().AlbumTitle(to_hstring(f[3]));
                }
                if (!f[5].empty()) {
                    try {
                        auto file = StorageFile::GetFileFromPathAsync(to_hstring(f[5])).get();
                        u.Thumbnail(RandomAccessStreamReference::CreateFromFile(file));
                    } catch (...) {}
                }
                u.Update();
            } else if (cmd == "state" && smtc && f.size() >= 2) {
                const std::string& s = f[1];
                if (s == "playing") smtc.PlaybackStatus(MediaPlaybackStatus::Playing);
                else if (s == "paused") smtc.PlaybackStatus(MediaPlaybackStatus::Paused);
                else if (s == "stopped") smtc.PlaybackStatus(MediaPlaybackStatus::Stopped);
                else { smtc.PlaybackStatus(MediaPlaybackStatus::Closed); smtc.DisplayUpdater().ClearAll(); smtc.DisplayUpdater().Update(); }
            } else if (cmd == "caps" && smtc && f.size() >= 3) {
                smtc.IsPreviousEnabled(f[1] == "1");
                smtc.IsNextEnabled(f[2] == "1");
            } else if (cmd == "rate") {
                HWND hwnd = f.size() >= 2 ? (HWND)(INT_PTR)_strtoi64(f[1].c_str(), nullptr, 10) : nullptr;
                std::thread([hwnd]() {
                    init_apartment(apartment_type::multi_threaded);
                    try {
                        auto ctx = Windows::Services::Store::StoreContext::GetDefault();
                        if (hwnd) ctx.as<::IInitializeWithWindow>()->Initialize(hwnd);
                        auto r = ctx.RequestRateAndReviewAppAsync().get();
                        auto st = r.Status();
                        if (st == Windows::Services::Store::StoreRateAndReviewStatus::Succeeded) say("rated\tok");
                        else if (st == Windows::Services::Store::StoreRateAndReviewStatus::CanceledByUser) say("rated\tcancel");
                        else say("rated\terror");
                    } catch (...) { say("rated\terror"); }
                }).detach();
            }
        } catch (...) {}
    }
    try { if (smtc) { smtc.PlaybackStatus(MediaPlaybackStatus::Closed); smtc.IsEnabled(false); } } catch (...) {}
    return 0;
}
