#define NOMINMAX
#include "LeakTrack.h"
#include <atomic>
#include <chrono>
#include <fstream>
#include <functional>
#include <iostream>
#include <mutex>
#include <random>
#include <thread>
#include <windows.h>
#include <winhttp.h>

namespace
{
using namespace leaktrack;

uint64_t monotonic()
{
    return static_cast<uint64_t>(std::chrono::duration_cast<std::chrono::milliseconds>(
                                     std::chrono::steady_clock::now().time_since_epoch())
                                     .count());
}

int64_t utcNow()
{
    return std::chrono::duration_cast<std::chrono::milliseconds>(
               std::chrono::system_clock::now().time_since_epoch())
        .count();
}

std::string bootId()
{
    std::random_device random;
    std::ostringstream out;
    for (int i = 0; i < 4; ++i)
    {
        out << std::hex << std::setw(8) << std::setfill('0') << random();
    }
    return out.str();
}

std::wstring wide(const std::string &value)
{
    return std::wstring(value.begin(), value.end());
}

struct Handle
{
    HINTERNET value;

    explicit Handle(HINTERNET handle) : value(handle)
    {
    }

    ~Handle()
    {
        if (value)
        {
            WinHttpCloseHandle(value);
        }
    }

    Handle(const Handle &) = delete;
    Handle &operator=(const Handle &) = delete;
};

int submit(const Work &work)
{
    const auto authority = work.api.substr(8);
    const auto colon = authority.find(':');
    const auto host = wide(authority.substr(0, colon));
    const auto port = colon == std::string::npos ? 443 : std::stoi(authority.substr(colon + 1));
    Handle session(WinHttpOpen(L"LeakTrackDevice/1", WINHTTP_ACCESS_TYPE_AUTOMATIC_PROXY,
                               WINHTTP_NO_PROXY_NAME, WINHTTP_NO_PROXY_BYPASS, 0));
    if (!session.value)
    {
        return 0;
    }
    WinHttpSetTimeouts(session.value, NetworkTimeoutMs, NetworkTimeoutMs, NetworkTimeoutMs, NetworkTimeoutMs);
    Handle connection(WinHttpConnect(session.value, host.c_str(), static_cast<INTERNET_PORT>(port), 0));
    if (!connection.value)
    {
        return 0;
    }
    const auto path = wide("/api/v1/iot/devices/" + work.device + "/readings");
    Handle request(WinHttpOpenRequest(connection.value, L"POST", path.c_str(), nullptr, WINHTTP_NO_REFERER,
                                      WINHTTP_DEFAULT_ACCEPT_TYPES, WINHTTP_FLAG_SECURE));
    if (!request.value)
    {
        return 0;
    }
    DWORD redirect = WINHTTP_OPTION_REDIRECT_POLICY_NEVER;
    if (!WinHttpSetOption(request.value, WINHTTP_OPTION_REDIRECT_POLICY, &redirect, sizeof(redirect)))
    {
        return 0;
    }
    const auto headers = wide("Content-Type: application/json\r\nX-Device-Key: " + work.key + "\r\n");
    // WinHTTP uses the Windows trust store and verifies both certificate chain and hostname.
    if (!WinHttpSendRequest(request.value, headers.c_str(), static_cast<DWORD>(headers.size()),
                            const_cast<char *>(work.payload.data()), static_cast<DWORD>(work.payload.size()),
                            static_cast<DWORD>(work.payload.size()), 0))
    {
        return 0;
    }
    if (!WinHttpReceiveResponse(request.value, nullptr))
    {
        return 0;
    }
    DWORD code = 0;
    DWORD size = sizeof(code);
    if (!WinHttpQueryHeaders(request.value, WINHTTP_QUERY_STATUS_CODE | WINHTTP_QUERY_FLAG_NUMBER,
                             WINHTTP_HEADER_NAME_BY_INDEX, &code, &size, WINHTTP_NO_HEADER_INDEX))
    {
        return 0;
    }
    return static_cast<int>(code);
}

bool appendLog(const std::string &row)
{
    std::ofstream out("var/measurements.jsonl", std::ios::app | std::ios::binary);
    out << row << '\n';
    out.flush();
    return out.good();
}

using Output = std::function<void(const std::string &)>;
constexpr char LoggerProbe[] = "{\"type\":\"logger-probe\"}";

const char *localized(const Engine &engine, const char *en, const char *uk)
{
    return engine.config().ukrainian ? uk : en;
}

void configureHiddenKey(Engine &engine, bool interactive, const Output &say)
{

    HANDLE console = GetStdHandle(STD_INPUT_HANDLE);
    DWORD mode = 0;
    if (!interactive || !GetConsoleMode(console, &mode))
    {
        say(localized(engine, "Interactive console required for hidden key entry.",
                      "Для прихованого "
                      "ключа потрібна "
                      "консоль."));
        return;
    }
    say(localized(engine, "Device key (hidden):",
                  "Ключ пристрою "
                  "(приховано):"));
    char buffer[128] = {};
    DWORD count = 0;
    if (!SetConsoleMode(console, mode & ~ENABLE_ECHO_INPUT))
    {
        say(localized(engine, "Console mode error.",
                      "Помилка режиму "
                      "консолі."));
        return;
    }
    BOOL read = ReadConsoleA(console, buffer, 127, &count, nullptr);
    SetConsoleMode(console, mode);
    std::string secret(buffer, count);
    SecureZeroMemory(buffer, sizeof(buffer));
    while (!secret.empty() && (secret.back() == '\r' || secret.back() == '\n'))
    {
        secret.pop_back();
    }
    if (read)
    {
        say(engine.command("set key " + secret));
    }
    else
    {
        say(localized(engine, "Key input failed.",
                      "Помилка "
                      "введення ключа."));
    }
    std::fill(secret.begin(), secret.end(), '\0');
    return;
}

bool applyVirtualInput(Raw &raw, double &flow, const Config &config, const std::string &name, double value)
{
    if (name == "contact" && (value == 0 || value == 1))
    {
        raw.contact = value == 1;
        return true;
    }
    else if (name == "humidity" && value >= 0 && value <= 100)
    {
        raw.humidity = static_cast<int>(std::lround(AdcMaximum * value / PercentMaximum));
        return true;
    }
    else if (name == "level" && value >= 0 && value <= config.levelScale)
    {
        raw.level = static_cast<int>(std::lround(AdcMaximum * value / config.levelScale));
        return true;
    }
    else if (name == "flow" && value >= 0 && value <= 10000)
    {
        flow = value;
        return true;
    }
    return false;
}
}

int main(int argc, char **argv)
{
    SetConsoleOutputCP(CP_UTF8);
    SetConsoleCP(CP_UTF8);
    std::ifstream script;
    std::istream *input = &std::cin;
    if (argc == 3 && std::string(argv[1]) == "--script")
    {
        script.open(argv[2]);
        if (!script)
        {
            std::cerr << "Cannot open script.\n";
            return 2;
        }
        input = &script;
    }
    else if (argc != 1)
    {
        std::cerr << "Usage: leaktrack-emulator [--script path]\n";
        return 2;
    }
    CreateDirectoryA("var", nullptr);
    Engine engine(bootId());
    std::atomic<bool> running{true};
    std::mutex rawMutex;
    std::mutex consoleMutex;
    Raw raw;
    double flow = 0;
    double pulseRemainder = 0;
    uint64_t start = monotonic();
    auto say = [&](const std::string &message)
    {
        std::lock_guard<std::mutex> lock(consoleMutex);
        std::cout << message << std::endl;
    };

    engine.loggingHealthy(appendLog(LoggerProbe));
    std::thread sampler(
        [&]
        {
            uint64_t previous = monotonic();
            while (running)
            {
                auto config = engine.config();
                std::this_thread::sleep_for(std::chrono::milliseconds(config.sampleMs));
                uint64_t now = monotonic();
                uint64_t elapsed = now - previous;
                previous = now;
                Raw snapshot;
                {
                    std::lock_guard<std::mutex> lock(rawMutex);
                    snapshot = raw;
                    pulseRemainder += flow * config.pulsesPerLitre * elapsed / MillisecondsPerMinute;
                    snapshot.pulses = static_cast<uint64_t>(pulseRemainder);
                    pulseRemainder -= snapshot.pulses;
                }
                engine.synchronize(now - start, utcNow());
                if (engine.sample(snapshot, elapsed, now - start))
                {
                    auto row = engine.latestLog();
                    engine.loggingHealthy(appendLog(row));
                    say(row);
                    say(engine.command("status"));
                }
            }
        });
    std::thread sender(
        [&]
        {
            while (running)
            {
                auto work = engine.take(monotonic() - start);
                if (work)
                {
                    int status = submit(*work);
                    engine.finish(work->id, status, monotonic() - start);
                    say(std::string(engine.config().ukrainian ? "HTTP: " : "HTTP / network: ") +
                        std::to_string(status));
                }
                std::this_thread::sleep_for(std::chrono::milliseconds(SenderPollMs));
            }
        });
    say("LeakTrack console. help; input contact|humidity|level|flow <value>; wait <ms>; quit. Secrets are "
        "never echoed by the application.");
    std::string line;
    while (std::getline(*input, line))
    {
        if (line == "quit")
        {
            break;
        }
        if (line == "key")
        {
            configureHiddenKey(engine, input == &std::cin, say);
            continue;
        }
        std::istringstream parser(line);
        std::string verb;
        std::string name;
        std::string extra;
        parser >> verb;
        if (verb == "wait")
        {
            unsigned ms = 0;
            if (parser >> ms && ms <= 3600000)
            {
                std::this_thread::sleep_for(std::chrono::milliseconds(ms));
            }
            else
            {
                say(localized(engine, "Invalid wait.",
                              "Неправильн"
                              "ий інтервал "
                              "очікування."));
            }
            continue;
        }
        if (verb == "input")
        {
            double value = 0;
            parser >> name;
            if (!(parser >> value) || parser >> extra || !std::isfinite(value))
            {
                say(localized(engine, "Invalid input.",
                              "Неправильн"
                              "е вхідне "
                              "значення."));
                continue;
            }
            auto config = engine.config();
            bool accepted = false;
            {
                std::lock_guard<std::mutex> lock(rawMutex);
                accepted = applyVirtualInput(raw, flow, config, name, value);
            }
            say(accepted ? (config.ukrainian ? "Вхід прийнято." : "Input accepted.")
                         : localized(engine, "Invalid input or range.",
                                     "Неправильне "
                                     "значення або "
                                     "діапазон."));
            continue;
        }
        if (line == "selftest")
        {
            engine.loggingHealthy(appendLog(LoggerProbe));
        }
        say(engine.command(line));
        std::fill(line.begin(), line.end(), '\0');
    }
    running = false;
    sampler.join();
    sender.join();
    return 0;
}
