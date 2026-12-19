#pragma once
#include <cstddef>
#include <cstdint>

namespace leaktrack
{
inline constexpr std::size_t Capacity = 100;
inline constexpr int AdcMaximum = 4095;
inline constexpr double PercentMaximum = 100.0;
inline constexpr double MeasurementMaximum = 9999999.0;
inline constexpr double MillisecondsPerMinute = 60000.0;
inline constexpr int64_t MinimumUtcMs = 1577836800000LL;
inline constexpr int64_t MaximumUtcMs = 4102444800000LL;
inline constexpr uint32_t NetworkTimeoutMs = 5000;
inline constexpr uint32_t SenderPollMs = 25;
inline constexpr unsigned MaximumRetryAttempts = 7;
inline constexpr uint64_t MaximumRetryDelayMs = 60000;
inline constexpr uint64_t RetryJitterRange = 251;
}
