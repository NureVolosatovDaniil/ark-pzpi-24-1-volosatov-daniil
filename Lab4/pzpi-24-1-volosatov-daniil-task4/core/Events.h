#pragma once
#include "Measurements.h"
#include <cstdio>
#include <ctime>
#include <iomanip>
#include <locale>
#include <sstream>
#include <string>

namespace leaktrack
{
inline std::string timestamp(int64_t epochMs)
{
    if (epochMs < MinimumUtcMs || epochMs > MaximumUtcMs)
    {
        return {};
    }
    std::time_t seconds = static_cast<std::time_t>(epochMs / 1000);
    std::tm utc{};
#ifdef _WIN32
    if (gmtime_s(&utc, &seconds) != 0)
    {
        return {};
    }
#else
    if (!gmtime_r(&seconds, &utc))
    {
        return {};
    }
#endif
    char date[24];
    char out[40];
    if (std::strftime(date, sizeof(date), "%Y-%m-%dT%H:%M:%S", &utc) == 0)
    {
        return {};
    }
    std::snprintf(out, sizeof(out), "%s.%03uZ", date, static_cast<unsigned>(epochMs % 1000));
    return out;
}

struct Event
{
    std::string id;
    std::string device;
    std::string payload;
    uint64_t mono = 0;
    int64_t utc = 0;
    Values values;
};

inline std::string measurements(const Values &v)
{
    std::ostringstream out;
    out.imbue(std::locale::classic());
    out << "\"leakSignal\":" << (v.contact ? "true" : "false") << ",\"humidity\":" << std::fixed
        << std::setprecision(2) << v.humidity << ",\"waterLevel\":" << std::setprecision(3) << v.level
        << ",\"flowRate\":" << v.flow;
    return out.str();
}

inline void seal(Event &event, int64_t utc)
{
    if (!event.payload.empty())
    {
        return;
    }
    const auto at = timestamp(utc);
    if (at.empty())
    {
        return;
    }
    event.utc = utc;
    event.payload = "{\"eventIdentifier\":\"" + event.id + "\",\"measuredAt\":\"" + at + "\"," +
                    measurements(event.values) + "}";
}

struct LogEntry
{
    Event event;
    std::string outcome = "sampled";
};

struct Work
{
    std::string id;
    std::string device;
    std::string api;
    std::string key;
    std::string payload;
};
}
