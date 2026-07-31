#include "ReadBarcode.h"
#include "Barcode.h"
#include "BarcodeFormat.h"
#include "ImageView.h"
#include "ReaderOptions.h"

using namespace ZXing;

std::string DecodePDF417(
        const uint8_t* data,
        int width,
        int height)
{
    if (data == nullptr)
        return "";

    if (width <= 0 || height <= 0)
        return "";

    ReaderOptions options;

    options.setFormats(BarcodeFormat::PDF417);
    options.setTryHarder(true);
    options.setTryRotate(true);
    options.setTryInvert(true);

    ImageView image(
            data,
            width,
            height,
            ImageFormat::Lum
    );

    Barcode result = ReadBarcode(image, options);

    if (!result.isValid())
        return "";

    const auto& bytes = result.bytes();

    std::string dump;

    for (uint8_t b : bytes)
    {
        char tmp[4];
        sprintf(tmp, "%02X ", b);
        dump += tmp;
    }

    return dump;
}