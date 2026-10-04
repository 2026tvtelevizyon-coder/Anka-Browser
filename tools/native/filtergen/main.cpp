/*
 * ANKA Browser — filtergen (C++17, host aracı)
 *
 * EasyList / uBlock Origin söz dizimindeki filtre listelerini okur, ANKA
 * Shield ikili biçimine (filters.bin) dönüştürür. Uygulamanın kendi C++
 * motoruyla (android/app/src/main/cpp/anka_filter_engine.cpp) aynı kaynağı
 * kullanır — böylece derleme zamanı ve çalışma zamanı davranışı aynıdır.
 *
 * Kullanım:
 *     filtergen -o filters.bin liste1.txt liste2.txt ...
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
#include "anka_filter_engine.h"

#include <cstdio>
#include <cstring>
#include <fstream>
#include <sstream>
#include <string>
#include <vector>

static bool read_file(const std::string &path, std::string &out) {
    std::ifstream in(path, std::ios::binary);
    if (!in) return false;
    std::ostringstream ss;
    ss << in.rdbuf();
    out = ss.str();
    return true;
}

int main(int argc, char **argv) {
    std::string output;
    std::vector<std::string> inputs;

    for (int i = 1; i < argc; i++) {
        if (std::strcmp(argv[i], "-o") == 0 && i + 1 < argc) {
            output = argv[++i];
        } else if (std::strncmp(argv[i], "--", 2) == 0) {
            // ileride eklenecek seçenekler
        } else {
            inputs.push_back(argv[i]);
        }
    }
    if (output.empty() || inputs.empty()) {
        std::fprintf(stderr, "kullanım: filtergen -o filters.bin <liste.txt> [liste2.txt ...]\n");
        return 2;
    }

    anka::FilterSet filters;
    for (const std::string &path : inputs) {
        std::string text;
        if (!read_file(path, text)) {
            std::fprintf(stderr, "uyarı: okunamadı: %s\n", path.c_str());
            continue;
        }
        size_t before = filters.net_rules().size();
        filters.add_list(text, path);
        std::fprintf(stderr, "  %-28s +%zu kural\n", path.c_str(),
                     filters.net_rules().size() - before);
    }

    std::vector<uint8_t> blob = filters.serialize();
    std::ofstream out(output, std::ios::binary);
    if (!out) {
        std::fprintf(stderr, "hata: çıktı yazılamadı: %s\n", output.c_str());
        return 1;
    }
    out.write(reinterpret_cast<const char *>(blob.data()),
              static_cast<std::streamsize>(blob.size()));
    out.close();

    const anka::Stats &s = filters.stats();
    std::printf("filters.bin yazıldı: %s\n", output.c_str());
    std::printf("  satır      : %llu\n", static_cast<unsigned long long>(s.lines));
    std::printf("  ağ kuralı  : %llu\n", static_cast<unsigned long long>(s.net_rules));
    std::printf("  kozmetik   : %llu\n", static_cast<unsigned long long>(s.cosmetic));
    std::printf("  atlanan    : %llu\n", static_cast<unsigned long long>(s.skipped));
    std::printf("  yinelenen  : %llu\n", static_cast<unsigned long long>(s.duplicates));
    std::printf("  boyut      : %.2f MB\n", static_cast<double>(blob.size()) / 1048576.0);

    // Geri okuma doğrulaması (round-trip) — bozuk çıktı asla paketlenmesin.
    anka::FilterSet verify;
    if (!anka::FilterSet::deserialize(blob.data(), blob.size(), verify)) {
        std::fprintf(stderr, "hata: serileştirme doğrulanamadı\n");
        return 1;
    }
    if (verify.net_rules().size() != filters.net_rules().size()) {
        std::fprintf(stderr, "hata: kural sayısı uyuşmuyor\n");
        return 1;
    }
    std::printf("  doğrulama  : tamam (%zu ağ kuralı geri okundu)\n", verify.net_rules().size());
    return 0;
}
