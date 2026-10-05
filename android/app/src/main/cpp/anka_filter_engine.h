/*
 * ANKA Browser — ANKA Shield filtre motoru (C++17)
 *
 * EasyList/uBlock Origin söz dizimindeki filtre listelerini ayrıştırır,
 * ikili (binary) biçime serileştirir ve çalışma zamanında URL eşleştirmesi
 * yapar. Aynı kaynak iki yerde kullanılır:
 *
 *   1) tools/native/filtergen  → derleme sırasında filters.bin üretir
 *   2) libanka.so (JNI)        → cihazda doğrudan eşleştirme yapar
 *
 * Kotlin tarafı (AdBlocker.kt) aynı ikili biçimi okuyabildiği için JNI
 * kütüphanesi bulunmayan cihazlarda saf Kotlin yolu devreye girer.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
#ifndef ANKA_FILTER_ENGINE_H
#define ANKA_FILTER_ENGINE_H

#include <cstdint>
#include <string>
#include <unordered_map>
#include <unordered_set>
#include <vector>

namespace anka {

/* İkili dosya sihirli sayısı ve sürümü */
constexpr char     kMagic[8]  = {'A', 'N', 'K', 'A', 'F', 'L', 'T', '1'};
constexpr uint32_t kVersion   = 1;

/* Kural türü */
enum class RuleKind : uint16_t { Block = 0, Allow = 1 };

/* Ağ kuralı bayrakları */
enum RuleFlags : uint16_t {
    kFlagHostAnchor  = 1u << 0,  // ||example.com^
    kFlagAnchorStart = 1u << 1,  // |http://...
    kFlagAnchorEnd   = 1u << 2,  // ...ad.js|
    kFlagRegex       = 1u << 3,  // /regex/
    kFlagWildcard    = 1u << 4,  // içinde * var
    kFlagSeparator   = 1u << 5,  // içinde ^ var
};

/* Kaynak türü bit maskesi (Kotlin tarafındaki sırayla aynı olmalı) */
enum TypeBit : uint16_t {
    kTypeDocument      = 1u << 0,
    kTypeSubdocument   = 1u << 1,
    kTypeScript        = 1u << 2,
    kTypeImage         = 1u << 3,
    kTypeStylesheet    = 1u << 4,
    kTypeObject        = 1u << 5,
    kTypeXhr           = 1u << 6,
    kTypeWebsocket     = 1u << 7,
    kTypeFont          = 1u << 8,
    kTypeMedia         = 1u << 9,
    kTypeOther         = 1u << 10,
    kTypeAll           = 0xFFFF,
};

/* Taraf maskesi */
enum PartyBit : uint16_t {
    kPartyFirst = 1u << 0,
    kPartyThird = 1u << 1,
    kPartyBoth  = kPartyFirst | kPartyThird,
};

struct NetRule {
    RuleKind   kind       = RuleKind::Block;
    uint16_t   type_mask  = kTypeAll;
    uint16_t   party_mask = kPartyBoth;
    uint16_t   flags      = 0;
    std::string pattern;         // eşleşecek desen (küçük harfli)
    std::string domains;         // "a.com|b.com" (boş = tüm alanlar)
};

struct CosmeticRule {
    RuleKind    kind = RuleKind::Block;   // Block = gizle (##), Allow = istisna (#@#)
    std::string domains;                  // "a.com|b.com" (boş = genel)
    std::string selector;                 // CSS seçici (veya ##+js scriptlet adı)
};

struct Stats {
    uint64_t lines       = 0;
    uint64_t net_rules   = 0;
    uint64_t cosmetic    = 0;
    uint64_t skipped     = 0;   // desteklenmeyen/açıklama satırları
    uint64_t duplicates  = 0;
};

class FilterSet {
public:
    /* Bir liste metnini ayrıştırır (birden fazla dosya için tekrar çağrılabilir). */
    void add_list(const std::string &text, const std::string &source_name);

    /* İkili biçime serileştirir. */
    std::vector<uint8_t> serialize() const;

    /* İkili biçimi okur. */
    static bool deserialize(const uint8_t *data, size_t size, FilterSet &out);

    /* Çalışma zamanı eşleştirmesi: true → istek engellenmeli. */
    bool should_block(const std::string &url, const std::string &page_url,
                      uint16_t resource_type) const;

    /* Verilen alan adı için gizleme CSS'i üretir. */
    std::string cosmetic_css(const std::string &host) const;

    /* İndeksleri kurar (deserialize sonrası). */
    void build_index();

    const std::vector<NetRule> &net_rules() const { return net_rules_; }
    const std::vector<CosmeticRule> &cosmetic_rules() const { return cosmetic_; }
    const Stats &stats() const { return stats_; }

private:
    std::vector<NetRule> net_rules_;
    std::vector<CosmeticRule> cosmetic_;
    Stats stats_;
    std::unordered_set<std::string> seen_;
    // basit hızlandırma indeksi: alan adı → kural indeksleri
    std::unordered_map<std::string, std::vector<uint32_t>> host_index_;
    std::vector<uint32_t> generic_index_;
};

/* Yardımcılar (Kotlin tarafı ile aynı davranış) */
std::string to_lower(const std::string &s);
std::string host_of(const std::string &url);
bool        is_third_party(const std::string &req_host, const std::string &page_host);
bool        wildcard_match(const std::string &pattern, const std::string &text);

}  // namespace anka

#endif  // ANKA_FILTER_ENGINE_H
