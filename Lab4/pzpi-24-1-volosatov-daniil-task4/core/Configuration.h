#pragma once
#include "Constants.h"
#include <algorithm>
#include <cmath>
#include <cstdlib>
#include <string>

namespace leaktrack
{
inline bool uuid(const std::string &value)
{
    if (value.size() != 36)
    {
        return false;
    }
    for (size_t i = 0; i < 36; ++i)
    {
        if (i == 8 || i == 13 || i == 18 || i == 23)
        {
            if (value[i] != '-')
            {
                return false;
            }
        }
        else if (!((value[i] >= '0' && value[i] <= '9') || (value[i] >= 'a' && value[i] <= 'f') ||
                   (value[i] >= 'A' && value[i] <= 'F')))
        {
            return false;
        }
    }
    return true;
}

inline bool httpsOrigin(const std::string &value)
{
    if (value.rfind("https://", 0) != 0 || value.size() > 250)
    {
        return false;
    }
    std::string authority = value.substr(8);
    auto colon = authority.find(':');
    std::string host = authority.substr(0, colon);
    if (host.empty() || host.front() == '.' || host.back() == '.')
    {
        return false;
    }
    for (char c : host)
    {
        if (!((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '.' ||
              c == '-'))
        {
            return false;
        }
    }
    if (colon != std::string::npos)
    {
        std::string port = authority.substr(colon + 1);
        if (port.empty() || port.size() > 5)
        {
            return false;
        }
        unsigned n = 0;
        for (char c : port)
        {
            if (c < '0' || c > '9')
            {
                return false;
            }
            n = n * 10 + static_cast<unsigned>(c - '0');
        }
        if (n == 0 || n > 65535)
        {
            return false;
        }
    }
    return true;
}

struct Config
{
    std::string device;
    std::string key;
    std::string api;
    bool ukrainian = false;
    bool network = true;
    uint32_t sampleMs = 100;
    uint32_t publishMs = 5000;
    uint32_t debounceMs = 30;
    size_t window = 5;
    double levelScale = 100;
    double pulsesPerLitre = 450;
    double humidityAlarm = 80;
    double levelAlarm = 10;
    double flowAlarm = 5;

    bool valid() const
    {
        const bool validTiming = sampleMs >= 20 && sampleMs <= 5000 && publishMs >= 1000 &&
                                 publishMs <= 3600000 && sampleMs <= publishMs && debounceMs >= 1 &&
                                 debounceMs <= 1000 && window >= 1 && window <= 32;
        const bool validCalibration = std::isfinite(levelScale) && levelScale > 0 &&
                                      levelScale <= MeasurementMaximum && std::isfinite(pulsesPerLitre) &&
                                      pulsesPerLitre >= 1 && pulsesPerLitre <= 1000000;
        const bool validThresholds =
            std::isfinite(humidityAlarm) && humidityAlarm >= 0 && humidityAlarm <= PercentMaximum &&
            std::isfinite(levelAlarm) && levelAlarm >= 0 && levelAlarm <= levelScale &&
            std::isfinite(flowAlarm) && flowAlarm >= 0 && flowAlarm <= MeasurementMaximum;
        const bool validIdentity =
            (device.empty() || uuid(device)) && (api.empty() || httpsOrigin(api)) &&
            (key.empty() || (key.size() >= 32 && key.size() <= 72 &&
                             std::all_of(key.begin(), key.end(),
                                         [](char character)
                                         {
                                             return character >= 33 && character <= 126;
                                         })));

        return validTiming && validCalibration && validThresholds && validIdentity;
    }

    bool provisioned() const
    {
        return valid() && !device.empty() && !key.empty() && !api.empty();
    }
};

namespace detail
{
enum class SettingResult
{
    Updated,
    InvalidNumber,
    InvalidInterval,
    UnknownSetting
};

inline SettingResult updateSetting(Config &candidate, const std::string &name, const std::string &value)
{
    if (name == "device")
    {
        candidate.device = value;
        return SettingResult::Updated;
    }
    if (name == "key")
    {
        candidate.key = value;
        return SettingResult::Updated;
    }
    if (name == "api")
    {
        candidate.api = value;
        return SettingResult::Updated;
    }

    char *end = nullptr;
    const double number = std::strtod(value.c_str(), &end);
    if (!end || *end || !std::isfinite(number))
    {
        return SettingResult::InvalidNumber;
    }

    if (name == "sample_ms" || name == "publish_ms" || name == "window" || name == "debounce_ms")
    {
        if (number < 1 || number > 3600000 || std::floor(number) != number)
        {
            return SettingResult::InvalidInterval;
        }
        if (name == "sample_ms")
        {
            candidate.sampleMs = static_cast<uint32_t>(number);
        }
        else if (name == "publish_ms")
        {
            candidate.publishMs = static_cast<uint32_t>(number);
        }
        else if (name == "window")
        {
            candidate.window = static_cast<size_t>(number);
        }
        else
        {
            candidate.debounceMs = static_cast<uint32_t>(number);
        }
        return SettingResult::Updated;
    }

    if (name == "level_scale_mm")
    {
        candidate.levelScale = number;
    }
    else if (name == "pulses_per_litre")
    {
        candidate.pulsesPerLitre = number;
    }
    else if (name == "humidity_alarm")
    {
        candidate.humidityAlarm = number;
    }
    else if (name == "level_alarm_mm")
    {
        candidate.levelAlarm = number;
    }
    else if (name == "flow_alarm_lpm")
    {
        candidate.flowAlarm = number;
    }
    else
    {
        return SettingResult::UnknownSetting;
    }
    return SettingResult::Updated;
}
}
}
