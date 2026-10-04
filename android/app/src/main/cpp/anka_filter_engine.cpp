/*
 * ANKA Browser — ANKA Shield filtre motoru (uygulama)
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
#include "anka_filter_engine.h"

#include "anka_url.h"

#include <algorithm>
#include <cstring>
#include <sstream>

namespace anka {

// ---------------------------------------------------------------- yardımcılar

std::string to_lower(const std::string &s) {
    std::string out;
    out.reserve(s.size());
    for (char c : s) out.push_back(static_cast<char>(::tolower(static_cast<unsigned char>(c))));
    return out;
}

std::string host_of(const std::string &url) {
    anka_url parsed;
    if (!anka_url_parse(url.c_str(), &parsed)) return {};
    return std::string(parsed.host);
}

bool is_third_party(const std::string &req_host, const std::string &page_host) {
    return anka_url_is_third_party(req_host.c_str(), page_host.c_str()) != 0;
}

static bool is_separator_char(char c) {
    // EasyList '^' tanımı: harf, rakam, '_', '-', '.', '%' dışındaki her şey (veya dizi sonu)
    if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')) return false;
    if (c >= '0' && c <= '9') return false;
    switch (c) {
        case '_': case '-': case '.': case '%': return false;
        default: return true;
    }
}

bool wildcard_match(const std::string &pattern, const std::string &text) {
    // '*' her şeyle, '^' ayırıcı karakterle eşleşir. Yinelemesiz (iteratif) eşleştirme.
    size_t p = 0, t = 0, star_p = std::string::npos, star_t = 0;
    while (t < text.size()) {
        if (p < pattern.size()) {
            char pc = pattern[p];
            if (pc == '*') { star_p = p++; star_t = t; continue; }
            if (pc == '^') {
                if (is_separator_char(text[t])) { p++; t++; continue; }
            } else if (pc == text[t]) { p++; t++; continue; }
        }
        if (star_p != std::string::npos) { p = star_p + 1; t = ++star_t; continue; }
        return false;
    }
    while (p < pattern.size() && pattern[p] == '*') p++;
    if (p < pattern.size() && pattern[p] == '^') {
        // dizi sonu da ayırıcı sayılır
        p++;
    }
    return p == pattern.size();
}

// ---------------------------------------------------------------- ayrıştırma

static uint16_t parse_type_option(const std::string &opt, bool *recognised) {
    *recognised = true;
    if (opt == "document")       return kTypeDocument;
    if (opt == "subdocument")    return kTypeSubdocument;
    if (opt == "script")         return kTypeScript;
    if (opt == "image")          return kTypeImage;
    if (opt == "stylesheet")     return kTypeStylesheet;
    if (opt == "object")         return kTypeObject;
    if (opt == "xmlhttprequest") return kTypeXhr;
    if (opt == "websocket")      return kTypeWebsocket;
    if (opt == "font")           return kTypeFont;
    if (opt == "media")          return kTypeMedia;
    if (opt == "other")          return kTypeOther;
    *recognised = false;
    return 0;
}

static std::vector<std::string> split(const std::string &s, char sep) {
    std::vector<std::string> parts;
    std::string cur;
    for (char c : s) {
        if (c == sep) { parts.push_back(cur); cur.clear(); }
        else cur.push_back(c);
    }
    parts.push_back(cur);
    return parts;
}

void FilterSet::add_list(const std::string &text, const std::string & /*source_name*/) {
    std::istringstream stream(text);
    std::string line;
    while (std::getline(stream, line)) {
        stats_.lines++;
        if (!line.empty() && line.back() == '\r') line.pop_back();
        if (line.empty() || line[0] == '!' || line[0] == '[' || line[0] == '#') {
            stats_.skipped++;
            continue;
        }

        // --- Kozmetik kurallar ---
        size_t cosmetic_pos = line.find("##");
        size_t exception_pos = line.find("#@#");
        if (exception_pos != std::string::npos &&
            (cosmetic_pos == std::string::npos || exception_pos < cosmetic_pos)) {
            std::string domains = line.substr(0, exception_pos);
            std::string selector = line.substr(exception_pos + 3);
            if (!selector.empty()) {
                CosmeticRule r;
                r.kind = RuleKind::Allow;
                r.domains = to_lower(domains);
                r.selector = selector;
                cosmetic_.push_back(std::move(r));
                stats_.cosmetic++;
            } else {
                stats_.skipped++;
            }
            continue;
        }
        if (cosmetic_pos != std::string::npos) {
            std::string domains = line.substr(0, cosmetic_pos);
            std::string selector = line.substr(cosmetic_pos + 2);
            if (selector.empty() || selector.rfind("+js(", 0) == 0) {
                stats_.skipped++;   // scriptlet enjeksiyonu bu sürümde desteklenmiyor
                continue;
            }
            CosmeticRule r;
            r.kind = RuleKind::Block;
            r.domains = to_lower(domains);
            r.selector = selector;
            cosmetic_.push_back(std::move(r));
            stats_.cosmetic++;
            continue;
        }
        if (line.find("#?#") != std::string::npos || line.find("$$") != std::string::npos) {
            stats_.skipped++;   // prosedürel / yanıt değiştiren kurallar atlandı
            continue;
        }

        // --- Ağ kuralları ---
        NetRule rule;
        std::string body = line;
        if (body.rfind("@@", 0) == 0) {
            rule.kind = RuleKind::Allow;
            body = body.substr(2);
        }

        std::string options;
        size_t dollar = body.find('$');
        if (dollar != std::string::npos) {
            options = body.substr(dollar + 1);
            body = body.substr(0, dollar);
        }

        bool suspicious = false;
        if (!options.empty()) {
            for (const std::string &raw_opt : split(options, ',')) {
                if (raw_opt.empty()) continue;
                bool negated = raw_opt[0] == '~';
                std::string opt = negated ? raw_opt.substr(1) : raw_opt;

                if (opt.rfind("domain=", 0) == 0) {
                    std::string doms = opt.substr(7);
                    std::string keep;
                    for (const std::string &d : split(doms, '|')) {
                        if (!d.empty() && d[0] != '~') {
                            if (!keep.empty()) keep.push_back('|');
                            keep += to_lower(d);
                        }
                    }
                    rule.domains = keep;
                    continue;
                }
                if (opt == "third-party")   { rule.party_mask = kPartyThird; continue; }
                if (opt == "first-party")   { rule.party_mask = kPartyFirst; continue; }
                if (opt == "important")     { continue; }
                if (opt == "removeparam" || opt.rfind("removeparam=", 0) == 0 ||
                    opt == "csp" || opt.rfind("csp=", 0) == 0 ||
                    opt == "replace" || opt.rfind("replace=", 0) == 0 ||
                    opt == "permissions" || opt.rfind("permissions=", 0) == 0) {
                    suspicious = true;   // yanıt gövdesini değiştiren kurallar engellenemez
                    continue;
                }
                bool recognised = false;
                uint16_t bit = parse_type_option(opt, &recognised);
                if (recognised) {
                    if (!negated) {
                        if (rule.type_mask == kTypeAll) rule.type_mask = bit;
                        else rule.type_mask |= bit;
                    } else {
                        rule.type_mask &= static_cast<uint16_t>(~bit);
                    }
                }
                // Bilinmeyen seçenekler sessizce yok sayılır.
            }
        }
        if (suspicious) { stats_.skipped++; continue; }

        body = to_lower(body);
        if (body.size() > 2 && body[0] == '/' && body.back() == '/') {
            rule.flags |= kFlagRegex;
            rule.pattern = body.substr(1, body.size() - 2);
        } else {
            if (body.rfind("||", 0) == 0) {
                rule.flags |= kFlagHostAnchor;
                body = body.substr(2);
            } else if (body.rfind("|", 0) == 0) {
                rule.flags |= kFlagAnchorStart;
                body = body.substr(1);
            }
            if (!body.empty() && body.back() == '|' && (rule.flags & kFlagRegex) == 0) {
                rule.flags |= kFlagAnchorEnd;
                body.pop_back();
            }
            if (body.find('*') != std::string::npos) rule.flags |= kFlagWildcard;
            if (body.find('^') != std::string::npos) rule.flags |= kFlagSeparator;
            rule.pattern = body;
        }
        if (rule.pattern.empty()) { stats_.skipped++; continue; }

        std::string key = std::to_string(static_cast<int>(rule.kind)) + "|" +
                          std::to_string(rule.type_mask) + "|" +
                          std::to_string(rule.party_mask) + "|" +
                          std::to_string(rule.flags) + "|" + rule.pattern + "|" + rule.domains;
        if (!seen_.insert(key).second) { stats_.duplicates++; continue; }

        net_rules_.push_back(std::move(rule));
        stats_.net_rules++;
    }
}

// ------------------------------------------------------------- serileştirme

static void put_u16(std::vector<uint8_t> &b, uint16_t v) {
    b.push_back(static_cast<uint8_t>(v & 0xFF));
    b.push_back(static_cast<uint8_t>((v >> 8) & 0xFF));
}
static void put_u32(std::vector<uint8_t> &b, uint32_t v) {
    for (int i = 0; i < 4; i++) b.push_back(static_cast<uint8_t>((v >> (8 * i)) & 0xFF));
}
static uint16_t get_u16(const uint8_t *d) { return static_cast<uint16_t>(d[0] | (d[1] << 8)); }
static uint32_t get_u32(const uint8_t *d) {
    return static_cast<uint32_t>(d[0]) | (static_cast<uint32_t>(d[1]) << 8) |
           (static_cast<uint32_t>(d[2]) << 16) | (static_cast<uint32_t>(d[3]) << 24);
}

std::vector<uint8_t> FilterSet::serialize() const {
    std::vector<uint8_t> out;
    out.resize(8);
    std::memcpy(out.data(), kMagic, 8);
    put_u32(out, kVersion);
    put_u32(out, static_cast<uint32_t>(net_rules_.size()));
    put_u32(out, static_cast<uint32_t>(cosmetic_.size()));
    put_u32(out, stats_.lines > 0xFFFFFFFFu ? 0xFFFFFFFFu : static_cast<uint32_t>(stats_.lines));
    put_u32(out, static_cast<uint32_t>(stats_.skipped));

    // dize havuzu (tekrarları paylaşır)
    std::vector<std::string> pool;
    std::unordered_map<std::string, uint32_t> pool_index;
    auto intern = [&](const std::string &s) -> uint32_t {
        if (s.empty()) return 0xFFFFFFFFu;
        auto it = pool_index.find(s);
        if (it != pool_index.end()) return it->second;
        uint32_t idx = static_cast<uint32_t>(pool.size());
        pool.push_back(s);
        pool_index.emplace(s, idx);
        return idx;
    };
    struct NetRec { uint32_t p, d; };
    std::vector<NetRec> net_refs;
    net_refs.reserve(net_rules_.size());
    for (const auto &r : net_rules_) net_refs.push_back({intern(r.pattern), intern(r.domains)});
    struct CosRec { uint32_t d, s; };
    std::vector<CosRec> cos_refs;
    cos_refs.reserve(cosmetic_.size());
    for (const auto &r : cosmetic_) cos_refs.push_back({intern(r.domains), intern(r.selector)});

    put_u32(out, static_cast<uint32_t>(pool.size()));
    for (const auto &s : pool) {
        put_u32(out, static_cast<uint32_t>(s.size()));
        out.insert(out.end(), s.begin(), s.end());
    }
    for (size_t i = 0; i < net_rules_.size(); i++) {
        const auto &r = net_rules_[i];
        put_u16(out, static_cast<uint16_t>(r.kind));
        put_u16(out, r.type_mask);
        put_u16(out, r.party_mask);
        put_u16(out, r.flags);
        put_u32(out, net_refs[i].p);
        put_u32(out, net_refs[i].d);
    }
    for (size_t i = 0; i < cosmetic_.size(); i++) {
        const auto &r = cosmetic_[i];
        put_u16(out, static_cast<uint16_t>(r.kind));
        put_u16(out, 0);
        put_u32(out, cos_refs[i].d);
        put_u32(out, cos_refs[i].s);
    }
    return out;
}

bool FilterSet::deserialize(const uint8_t *data, size_t size, FilterSet &out) {
    if (size < 32 || std::memcmp(data, kMagic, 8) != 0) return false;
    size_t off = 8;
    uint32_t version = get_u32(data + off); off += 4;
    if (version != kVersion) return false;
    uint32_t net_count = get_u32(data + off); off += 4;
    uint32_t cos_count = get_u32(data + off); off += 4;
    uint32_t lines = get_u32(data + off); off += 4;
    uint32_t skipped = get_u32(data + off); off += 4;
    uint32_t pool_count = get_u32(data + off); off += 4;
    std::vector<std::string> pool;
    pool.reserve(pool_count);
    for (uint32_t i = 0; i < pool_count; i++) {
        if (off + 4 > size) return false;
        uint32_t len = get_u32(data + off); off += 4;
        if (off + len > size) return false;
        pool.emplace_back(reinterpret_cast<const char *>(data + off), len);
        off += len;
    }
    auto ref = [&](uint32_t idx, std::string &dst) {
        if (idx == 0xFFFFFFFFu || idx >= pool.size()) { dst.clear(); return; }
        dst = pool[idx];
    };
    for (uint32_t i = 0; i < net_count; i++) {
        if (off + 16 > size) return false;
        NetRule r;
        r.kind = static_cast<RuleKind>(get_u16(data + off)); off += 2;
        r.type_mask = get_u16(data + off); off += 2;
        r.party_mask = get_u16(data + off); off += 2;
        r.flags = get_u16(data + off); off += 2;
        ref(get_u32(data + off), r.pattern); off += 4;
        ref(get_u32(data + off), r.domains); off += 4;
        out.net_rules_.push_back(std::move(r));
    }
    for (uint32_t i = 0; i < cos_count; i++) {
        if (off + 12 > size) return false;
        CosmeticRule r;
        r.kind = static_cast<RuleKind>(get_u16(data + off)); off += 2;
        off += 2;
        ref(get_u32(data + off), r.domains); off += 4;
        ref(get_u32(data + off), r.selector); off += 4;
        out.cosmetic_.push_back(std::move(r));
    }
    out.stats_.lines = lines;
    out.stats_.skipped = skipped;
    out.stats_.net_rules = net_count;
    out.stats_.cosmetic = cos_count;
    out.build_index();
    return true;
}

// ------------------------------------------------------------------ indeks

static std::string first_token(const std::string &pattern) {
    // Desendeki en uzun alfanümerik parçayı hızlı arama anahtarı olarak kullan.
    std::string best, cur;
    for (char c : pattern) {
        if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '.' || c == '-') {
            cur.push_back(c);
        } else {
            if (cur.size() > best.size()) best = cur;
            cur.clear();
        }
    }
    if (cur.size() > best.size()) best = cur;
    return best.size() >= 3 ? best : std::string();
}

void FilterSet::build_index() {
    host_index_.clear();
    generic_index_.clear();
    for (uint32_t i = 0; i < net_rules_.size(); i++) {
        const NetRule &r = net_rules_[i];
        std::string token = first_token(r.pattern);
        if (!token.empty()) host_index_[token].push_back(i);
        else generic_index_.push_back(i);
    }
}

// ------------------------------------------------------------ eşleştirme

static bool rule_matches(const NetRule &r, const std::string &url, const std::string &host,
                         const std::string &page_host, uint16_t type,
                         std::string *regex_scratch) {
    (void)regex_scratch;
    if (type != 0 && (r.type_mask & type) == 0) return false;
    if (r.party_mask != kPartyBoth) {
        bool third = is_third_party(host, page_host);
        if (third && !(r.party_mask & kPartyThird)) return false;
        if (!third && !(r.party_mask & kPartyFirst)) return false;
    }
    if (!r.domains.empty()) {
        bool found = false;
        size_t start = 0;
        while (start <= r.domains.size()) {
            size_t bar = r.domains.find('|', start);
            std::string d = r.domains.substr(start, bar == std::string::npos
                                                        ? std::string::npos : bar - start);
            if (!d.empty() && page_host.size() >= d.size() &&
                page_host.compare(page_host.size() - d.size(), d.size(), d) == 0) {
                found = true;
                break;
            }
            if (bar == std::string::npos) break;
            start = bar + 1;
        }
        if (!found) return false;
    }
    if (r.flags & kFlagRegex) {
        // Basitleştirilmiş regex desteği: desen doğrudan aranır.
        return url.find(r.pattern) != std::string::npos;
    }
    if (r.flags & kFlagHostAnchor) {
        std::string candidate = host + url.substr(std::min(url.size(), url.find(host) + host.size()));
        std::string target = r.pattern;
        // ||desen  →  alan adı kökünden başlayarak ara
        size_t host_pos = url.find(host);
        std::string tail = host_pos == std::string::npos ? url : url.substr(host_pos);
        bool tail_match = wildcard_match(target, tail);
        (void)candidate;
        if (!tail_match) return false;
        if (r.flags & kFlagAnchorEnd) {
            return !tail.empty() && tail.back() == target.back();
        }
        return true;
    }
    if (r.flags & kFlagAnchorStart) {
        bool m = wildcard_match(r.pattern, url);
        if (!m) return false;
    } else if (!wildcard_match(std::string("*") + r.pattern + std::string("*"), url)) {
        return false;
    }
    if (r.flags & kFlagAnchorEnd) {
        return url.size() >= r.pattern.size() &&
               url.compare(url.size() - r.pattern.size(), r.pattern.size(), r.pattern) == 0;
    }
    return true;
}

bool FilterSet::should_block(const std::string &url_in, const std::string &page_url_in,
                             uint16_t resource_type) const {
    std::string url = to_lower(url_in);
    std::string host = host_of(url);
    std::string page_host = host_of(page_url_in);
    if (host.empty()) return false;

    std::vector<uint32_t> candidates;
    for (const auto &entry : host_index_) {
        if (url.find(entry.first) != std::string::npos) {
            candidates.insert(candidates.end(), entry.second.begin(), entry.second.end());
        }
    }
    candidates.insert(candidates.end(), generic_index_.begin(), generic_index_.end());

    bool blocked = false;
    for (uint32_t idx : candidates) {
        const NetRule &r = net_rules_[idx];
        if (!rule_matches(r, url, host, page_host, resource_type, nullptr)) continue;
        if (r.kind == RuleKind::Allow) return false;   // istisna kuralı engellemeyi iptal eder
        blocked = true;
    }
    return blocked;
}

std::string FilterSet::cosmetic_css(const std::string &host_in) const {
    std::string host = to_lower(host_in);
    std::string css;
    for (const auto &r : cosmetic_) {
        if (r.kind != RuleKind::Block) continue;
        bool applies = r.domains.empty();
        if (!applies) {
            size_t start = 0;
            while (start <= r.domains.size()) {
                size_t bar = r.domains.find('|', start);
                std::string d = r.domains.substr(start, bar == std::string::npos
                                                            ? std::string::npos : bar - start);
                if (!d.empty() && host.size() >= d.size() &&
                    host.compare(host.size() - d.size(), d.size(), d) == 0) {
                    applies = true;
                    break;
                }
                if (bar == std::string::npos) break;
                start = bar + 1;
            }
        }
        if (!applies || r.selector.empty()) continue;
        css += r.selector;
        css += ", ";
    }
    if (css.size() > 2) css.erase(css.size() - 2);
    return css;
}

}  // namespace anka
