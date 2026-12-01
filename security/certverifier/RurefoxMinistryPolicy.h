/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

/* rurefox: policy for the Russian Ministry of Digital Development CA.
 *
 * The root is a third-party trust anchor (see RurefoxTrustAnchors.h). Two
 * issuing CAs are shipped only to build paths for servers that send the leaf
 * alone. A chain ending at the root is accepted only as leaf -> one of the two
 * pinned issuing CAs (exact DER) -> root, and the leaf names must fall within
 * the domains listed in the "security.rurefox.ministry_ca.permitted" pref.
 */

#ifndef RurefoxMinistryPolicy_h
#define RurefoxMinistryPolicy_h

#include "mozpkix/Input.h"
#include "mozpkix/Result.h"
#include "nsTArray.h"

namespace mozilla {
namespace psm {

// Pref with the permitted DNS names: comma-separated, punycode, e.g.
// "ru,xn--p1ai,su,bank.com". Each entry covers the domain and its subdomains.
// Empty means the root is not trusted at all.
inline constexpr char kRurefoxMinistryPermittedPref[] =
    "security.rurefox.ministry_ca.permitted";

// Starts watching the pref. Must be called on the main thread; later calls do
// nothing.
void InitRurefoxMinistryPolicy();

// True if aIssuerName is the encoded subject of the Ministry root.
bool IsRurefoxMinistryRootSubject(pkix::Input aIssuerName);

// Fills aOut with the DER NameConstraints currently imposed on the root.
// Returns false if the policy has not been initialized yet, in which case the
// built-in constraints from NSS (.ru, .xn--p1ai, .su) apply.
bool GetRurefoxMinistryNameConstraints(nsTArray<uint8_t>& aOut);

// Checks a built chain, leaf first. Chains not ending at the Ministry root
// pass untouched.
pkix::Result CheckRurefoxMinistryChain(
    const nsTArray<nsTArray<uint8_t>>& aCertArray);

}  // namespace psm
}  // namespace mozilla

#endif  // RurefoxMinistryPolicy_h
