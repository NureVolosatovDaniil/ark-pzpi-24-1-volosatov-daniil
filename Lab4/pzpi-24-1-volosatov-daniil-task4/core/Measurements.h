#pragma once
#include "Configuration.h"
#include <deque>
#include <optional>

namespace leaktrack
{
struct Raw
{
    bool contact = false;
    int humidity = 1843;
    int level = 0;
    uint64_t pulses = 0;
};

struct Values
{
    bool contact = false;
    double humidity = 0;
    double level = 0;
    double flow = 0;
};

inline bool validValues(const Values &v)
{
    return std::isfinite(v.humidity) && v.humidity >= 0 && v.humidity <= PercentMaximum &&
           std::isfinite(v.level) && v.level >= 0 && v.level <= MeasurementMaximum && std::isfinite(v.flow) &&
           v.flow >= 0 && v.flow <= MeasurementMaximum;
}

class Processor
{
    std::deque<double> humidities_;
    std::deque<double> levels_;

    struct FlowInterval
    {
        double pulses;
        uint64_t elapsedMs;
    };

    static constexpr uint64_t FlowWindowMs = 5000;
    std::deque<FlowInterval> flowIntervals_;
    double flowPulses_ = 0;
    uint64_t flowElapsedMs_ = 0;
    double flowCalibration_ = 0;

    void resetFlow()
    {
        flowIntervals_.clear();
        flowPulses_ = 0;
        flowElapsedMs_ = 0;
        flowCalibration_ = 0;
    }

    double aggregateFlow(uint64_t pulses, uint64_t elapsedMs, double calibration)
    {
        if (calibration != flowCalibration_)
        {
            resetFlow();
            flowCalibration_ = calibration;
        }
        flowIntervals_.push_back({static_cast<double>(pulses), elapsedMs});
        flowPulses_ += static_cast<double>(pulses);
        flowElapsedMs_ += elapsedMs;
        // Retain whole acquisition intervals spanning at least five seconds.
        // Startup uses actual accumulated time rather than assuming a full window.
        while (flowIntervals_.size() > 1 && flowElapsedMs_ - flowIntervals_.front().elapsedMs >= FlowWindowMs)
        {
            flowPulses_ -= flowIntervals_.front().pulses;
            flowElapsedMs_ -= flowIntervals_.front().elapsedMs;
            flowIntervals_.pop_front();
        }
        return MillisecondsPerMinute * flowPulses_ / (calibration * flowElapsedMs_);
    }

    bool stable_ = false;
    bool candidate_ = false;
    uint64_t since_ = 0;

    static double average(const std::deque<double> &values)
    {
        double sum = 0;
        for (double v : values)
        {
            sum += v;
        }
        return sum / values.size();
    }

public:
    std::optional<Values> process(const Raw &raw, uint64_t elapsedMs, uint64_t now, const Config &config)
    {
        if (!config.valid() || elapsedMs == 0 || raw.humidity < 0 || raw.humidity > AdcMaximum ||
            raw.level < 0 || raw.level > AdcMaximum)
        {
            resetFlow();
            return {};
        }
        if (raw.contact != candidate_)
        {
            candidate_ = raw.contact;
            since_ = now;
        }
        if (now - since_ >= config.debounceMs)
        {
            stable_ = candidate_;
        }
        // ADC values are linear simulation inputs; only the analogue channels use a moving average.
        humidities_.push_back(PercentMaximum * raw.humidity / static_cast<double>(AdcMaximum));
        levels_.push_back(config.levelScale * raw.level / static_cast<double>(AdcMaximum));
        while (humidities_.size() > config.window)
        {
            humidities_.pop_front();
        }
        while (levels_.size() > config.window)
        {
            levels_.pop_front();
        }
        const double intervalFlow = MillisecondsPerMinute * raw.pulses / (config.pulsesPerLitre * elapsedMs);
        if (!std::isfinite(intervalFlow) || intervalFlow > MeasurementMaximum)
        {
            resetFlow();
            return {};
        }
        // Divide aggregated volume by aggregated elapsed time; do not average per-sample rates.
        Values values{stable_, average(humidities_), average(levels_),
                      aggregateFlow(raw.pulses, elapsedMs, config.pulsesPerLitre)};
        return validValues(values) ? std::optional<Values>(values) : std::nullopt;
    }
};

inline bool emergency(const Values &value, const Config &config)
{
    return value.contact || value.humidity >= config.humidityAlarm || value.level >= config.levelAlarm ||
           value.flow >= config.flowAlarm;
}
}
