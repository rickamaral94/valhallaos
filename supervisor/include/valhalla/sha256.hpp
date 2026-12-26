#pragma once
#include <string>
namespace valhalla {
// Self-contained SHA-256 (FIPS 180-4); no external crypto dependency.
std::string sha256_hex(const std::string& input);
}  // namespace valhalla
