#pragma once

#include <string>
#include <cstdint>

std::string DecodePDF417(
    const uint8_t* data,
    int width,
    int height
);