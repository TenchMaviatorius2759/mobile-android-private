/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

#include "RurefoxMinistryPolicy.h"

#include <string.h>

#include <utility>

#include "RurefoxTrustAnchors.h"
#include "mozilla/Preferences.h"
#include "mozilla/StaticMutex.h"
#include "nsCharSeparatedTokenizer.h"
#include "nsReadableUtils.h"
#include "nsString.h"
#include "nsThreadUtils.h"

using namespace mozilla::pkix;

namespace mozilla {
namespace psm {

namespace {

// 3 zones and up to 100 own domains, with some room.
constexpr size_t kMaxPermittedNames = 128;
constexpr size_t kMaxNameLength = 253;

StaticMutex sMutex MOZ_UNANNOTATED;
bool sInitialized = false;
bool sHaveConstraints = false;
bool sDisabled = false;

nsTArray<uint8_t>& Constraints() {
  static nsTArray<uint8_t> sConstraints;
  return sConstraints;
}

bool BytesEqual(const uint8_t* aData, size_t aLength, const uint8_t* aExpected,
                size_t aExpectedLength) {
  return aLength == aExpectedLength && memcmp(aData, aExpected, aLength) == 0;
}

bool IsValidName(const nsACString& aName) {
  if (aName.IsEmpty() || aName.Length() > kMaxNameLength ||
      aName.First() == '.' || aName.Last() == '.') {
    return false;
  }
  char previous = 0;
  for (uint32_t i = 0; i < aName.Length(); ++i) {
    char c = aName[i];
    bool ok = (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '-' ||
              c == '.';
    if (!ok || (c == '.' && previous == '.')) {
      return false;
    }
    previous = c;
  }
  return true;
}

void AppendLength(nsTArray<uint8_t>& aOut, size_t aLength) {
  if (aLength < 0x80) {
    aOut.AppendElement(static_cast<uint8_t>(aLength));
  } else if (aLength <= 0xff) {
    aOut.AppendElement(0x81);
    aOut.AppendElement(static_cast<uint8_t>(aLength));
  } else {
    aOut.AppendElement(0x82);
    aOut.AppendElement(static_cast<uint8_t>(aLength >> 8));
    aOut.AppendElement(static_cast<uint8_t>(aLength & 0xff));
  }
}

void AppendTLV(nsTArray<uint8_t>& aOut, uint8_t aTag,
               const nsTArray<uint8_t>& aValue) {
  aOut.AppendElement(aTag);
  AppendLength(aOut, aValue.Length());
  aOut.AppendElements(aValue);
}

// GeneralSubtree ::= SEQUENCE { base GeneralName } with a dNSName [2] or an
// iPAddress [7] base.
void AppendSubtree(nsTArray<uint8_t>& aOut, uint8_t aNameTag,
                   const uint8_t* aData, size_t aLength) {
  nsTArray<uint8_t> name;
  name.AppendElements(aData, aLength);
  nsTArray<uint8_t> base;
  AppendTLV(base, aNameTag, name);
  AppendTLV(aOut, 0x30, base);
}

// NameConstraints with the given permitted DNS names and every IPv4 and IPv6
// address excluded: a DNS-only permitted list says nothing about IP names.
void BuildConstraints(const nsTArray<nsCString>& aNames,
                      nsTArray<uint8_t>& aOut) {
  nsTArray<uint8_t> permitted;
  for (const auto& name : aNames) {
    AppendSubtree(permitted, 0x82,
                  reinterpret_cast<const uint8_t*>(name.get()), name.Length());
  }
  if (aNames.IsEmpty()) {
    // Nothing is trusted: permit only the reserved .invalid TLD.
    static const char kNothing[] = "invalid";
    AppendSubtree(permitted, 0x82, reinterpret_cast<const uint8_t*>(kNothing),
                  sizeof(kNothing) - 1);
  }

  static const uint8_t kZeros[32] = {};
  nsTArray<uint8_t> excluded;
  AppendSubtree(excluded, 0x87, kZeros, 8);
  AppendSubtree(excluded, 0x87, kZeros, 32);

  nsTArray<uint8_t> body;
  AppendTLV(body, 0xa0, permitted);
  AppendTLV(body, 0xa1, excluded);
  aOut.Clear();
  AppendTLV(aOut, 0x30, body);
}

void OnPermittedPrefChanged(const char*, void*) {
  nsAutoCString value;
  if (NS_FAILED(Preferences::GetCString(kRurefoxMinistryPermittedPref, value))) {
    value.AssignLiteral("ru,xn--p1ai,su");
  }

  nsTArray<nsCString> names;
  for (const auto& token : nsCCharSeparatedTokenizer(value, ',').ToRange()) {
    nsAutoCString name(token);
    name.Trim(" \t");
    ToLowerCase(name);
    if (IsValidName(name) && !names.Contains(name) &&
        names.Length() < kMaxPermittedNames) {
      names.AppendElement(name);
    }
  }

  nsTArray<uint8_t> constraints;
  BuildConstraints(names, constraints);

  StaticMutexAutoLock lock(sMutex);
  Constraints() = std::move(constraints);
  sHaveConstraints = true;
  sDisabled = names.IsEmpty();
}

}  // namespace

void InitRurefoxMinistryPolicy() {
  if (!NS_IsMainThread()) {
    return;
  }
  {
    StaticMutexAutoLock lock(sMutex);
    if (sInitialized) {
      return;
    }
    sInitialized = true;
  }
  (void)Preferences::RegisterCallbackAndCall(OnPermittedPrefChanged,
                                             kRurefoxMinistryPermittedPref);
}

bool IsRurefoxMinistryRootSubject(Input aIssuerName) {
  return BytesEqual(aIssuerName.UnsafeGetData(), aIssuerName.GetLength(),
                    kRussianTrustedRootSubject,
                    sizeof(kRussianTrustedRootSubject));
}

bool GetRurefoxMinistryNameConstraints(nsTArray<uint8_t>& aOut) {
  StaticMutexAutoLock lock(sMutex);
  if (!sHaveConstraints) {
    return false;
  }
  aOut = Constraints().Clone();
  return true;
}

pkix::Result CheckRurefoxMinistryChain(
    const nsTArray<nsTArray<uint8_t>>& aCertArray) {
  if (aCertArray.IsEmpty()) {
    return pkix::Success;
  }
  const nsTArray<uint8_t>& root = aCertArray.LastElement();
  // An issuing CA the user installed in Android as a root would skip the
  // domain rules. Rejecting this path makes the builder go on to the Ministry
  // root, where they apply.
  if (BytesEqual(root.Elements(), root.Length(), kRussianTrustedSubCA2022,
                 sizeof(kRussianTrustedSubCA2022)) ||
      BytesEqual(root.Elements(), root.Length(), kRussianTrustedSubCA2024,
                 sizeof(kRussianTrustedSubCA2024))) {
    return pkix::Result::ERROR_UNTRUSTED_ISSUER;
  }
  if (!BytesEqual(root.Elements(), root.Length(), kRussianTrustedRootCA,
                  sizeof(kRussianTrustedRootCA))) {
    return pkix::Success;
  }

  {
    StaticMutexAutoLock lock(sMutex);
    if (sDisabled) {
      return pkix::Result::ERROR_UNTRUSTED_ISSUER;
    }
  }

  // Exactly leaf -> pinned issuing CA -> root: the root never signs sites
  // directly and no other intermediate is accepted.
  if (aCertArray.Length() != 3) {
    return pkix::Result::ERROR_UNTRUSTED_ISSUER;
  }
  const nsTArray<uint8_t>& issuer = aCertArray[1];
  bool pinned = BytesEqual(issuer.Elements(), issuer.Length(),
                           kRussianTrustedSubCA2022,
                           sizeof(kRussianTrustedSubCA2022)) ||
                BytesEqual(issuer.Elements(), issuer.Length(),
                           kRussianTrustedSubCA2024,
                           sizeof(kRussianTrustedSubCA2024));
  return pinned ? pkix::Success : pkix::Result::ERROR_UNTRUSTED_ISSUER;
}

}  // namespace psm
}  // namespace mozilla
