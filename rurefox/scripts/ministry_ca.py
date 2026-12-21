#!/usr/bin/env python3
# This Source Code Form is subject to the terms of the Mozilla Public
# License, v. 2.0. If a copy of the MPL was not distributed with this
# file, You can obtain one at http://mozilla.org/MPL/2.0/.
"""Корневой сертификат Минцифры: проверка, загрузка и генерация кода для Gecko.

Скрипт лежит в rurefox/scripts/ форка Firefox и правит файлы этого же дерева.

Команды:
  verify          проверить certificates/russian_trusted_root_ca.pem по lock-файлу
  fetch           скачать сертификат с официального адреса и проверить
  check-tree      убедиться, что в коде Gecko ровно этот сертификат
  update-tree     перегенерировать байты сертификата в коде Gecko

Lock-файл и список официальных адресов взяты из проекта Ruthenium
(BSD-3-Clause, см. third_party/ruthenium/LICENSE).
"""

from __future__ import annotations

import argparse
import base64
import datetime as dt
import hashlib
import json
import os
import sys
import tempfile
import urllib.parse
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
PEM_PATH = ROOT / "certificates" / "russian_trusted_root_ca.pem"
LOCK_PATH = ROOT / "certificates" / "ministry-ca-lock.json"

EXPECTED_NAME = {
    "C": "RU",
    "O": "The Ministry of Digital Development and Communications",
    "CN": "Russian Trusted Root CA",
}
MIN_RSA_BITS = 4096
MIN_REMAINING_DAYS = 365
MAX_DOWNLOAD_BYTES = 64 * 1024
OFFICIAL_HOST = "gu-st.ru"

# Разрешённые зоны. Точка в начале означает «всё ниже зоны»: bank.ru, pay.bank.ru.
PERMITTED_DNS = [".ru", ".xn--p1ai", ".su"]  # .xn--p1ai — это .рф
# Исключаем все IP-адреса, иначе ограничение по DNS их не касается
# (тот самый пробел, который Ruthenium держит в бэклоге).
EXCLUDED_IP = [bytes(8), bytes(32)]  # 0.0.0.0/0 и ::/0


class CertError(Exception):
    pass


# --- DER -------------------------------------------------------------------

def der_tlv(data: bytes, offset: int) -> tuple[int, int, int, int]:
    """Вернуть (tag, начало значения, длина значения, конец элемента)."""
    tag = data[offset]
    length = data[offset + 1]
    pos = offset + 2
    if length & 0x80:
        count = length & 0x7F
        if count == 0 or count > 4:
            raise CertError("неподдерживаемая длина DER")
        length = int.from_bytes(data[pos : pos + count], "big")
        pos += count
    end = pos + length
    if end > len(data):
        raise CertError("DER обрезан")
    return tag, pos, length, end


def der_encode(tag: int, value: bytes) -> bytes:
    n = len(value)
    if n < 0x80:
        return bytes([tag, n]) + value
    raw = n.to_bytes((n.bit_length() + 7) // 8, "big")
    return bytes([tag, 0x80 | len(raw)]) + raw + value


def subject_der(cert_der: bytes) -> bytes:
    """Вырезать subject из TBSCertificate как есть, без перекодирования."""
    _, cert_start, _, _ = der_tlv(cert_der, 0)
    _, tbs_start, _, _ = der_tlv(cert_der, cert_start)
    pos = tbs_start
    if cert_der[pos] == 0xA0:  # [0] version
        pos = der_tlv(cert_der, pos)[3]
    for _ in range(4):  # serialNumber, signature, issuer, validity
        pos = der_tlv(cert_der, pos)[3]
    tag, _, _, end = der_tlv(cert_der, pos)
    if tag != 0x30:
        raise CertError("subject не найден")
    return cert_der[pos:end]


def name_constraints_der() -> bytes:
    permitted = b"".join(
        der_encode(0x30, der_encode(0x82, name.encode("ascii")))
        for name in PERMITTED_DNS
    )
    excluded = b"".join(
        der_encode(0x30, der_encode(0x87, addr)) for addr in EXCLUDED_IP
    )
    return der_encode(0x30, der_encode(0xA0, permitted) + der_encode(0xA1, excluded))


# --- проверка --------------------------------------------------------------

def load_lock() -> dict:
    lock = json.loads(LOCK_PATH.read_text(encoding="utf-8"))
    for url in (lock["primary_url"], lock["secondary_url"]):
        parsed = urllib.parse.urlsplit(url)
        if parsed.scheme != "https" or parsed.hostname != OFFICIAL_HOST:
            raise CertError(f"в lock-файле неофициальный адрес: {url}")
    return lock


def pem_to_der(pem: str) -> bytes:
    begin, end = "-----BEGIN CERTIFICATE-----", "-----END CERTIFICATE-----"
    if pem.count(begin) != 1 or pem.count(end) != 1:
        raise CertError("в PEM должен быть ровно один сертификат")
    body = pem.split(begin, 1)[1].split(end, 1)[0]
    return base64.b64decode("".join(body.split()), validate=True)


def canonical_pem(der: bytes) -> bytes:
    b64 = base64.b64encode(der).decode("ascii")
    lines = [b64[i : i + 64] for i in range(0, len(b64), 64)]
    return ("-----BEGIN CERTIFICATE-----\n" + "\n".join(lines)
            + "\n-----END CERTIFICATE-----\n").encode("ascii")


def verify_der(der: bytes, expected_sha256: str) -> list[str]:
    """Проверить сертификат. Возвращает предупреждения, ошибки бросает."""
    digest = hashlib.sha256(der).hexdigest()
    if digest != expected_sha256:
        raise CertError(f"SHA-256 {digest} не совпадает с lock {expected_sha256}")

    try:
        from cryptography import x509
        from cryptography.hazmat.primitives.asymmetric import padding, rsa
    except ImportError as error:
        raise CertError("нужен пакет cryptography: pip install cryptography") from error

    cert = x509.load_der_x509_certificate(der)
    oids = {"C": x509.NameOID.COUNTRY_NAME, "O": x509.NameOID.ORGANIZATION_NAME,
            "CN": x509.NameOID.COMMON_NAME}
    for name in (cert.subject, cert.issuer):
        if len(name) != len(EXPECTED_NAME):
            raise CertError(f"лишние атрибуты в имени: {name.rfc4514_string()}")
        for key, oid in oids.items():
            values = [a.value for a in name.get_attributes_for_oid(oid)]
            if values != [EXPECTED_NAME[key]]:
                raise CertError(f"{key}={values}, ожидалось {EXPECTED_NAME[key]}")

    if subject_der(der) != cert.subject.public_bytes():
        raise CertError("ручной разбор subject расходится с cryptography")

    key = cert.public_key()
    if not isinstance(key, rsa.RSAPublicKey) or key.key_size < MIN_RSA_BITS:
        raise CertError("ожидался RSA-ключ не короче 4096 бит")
    key.verify(cert.signature, cert.tbs_certificate_bytes,
               padding.PKCS1v15(), cert.signature_hash_algorithm)

    bc = cert.extensions.get_extension_for_class(x509.BasicConstraints)
    if not (bc.critical and bc.value.ca):
        raise CertError("BasicConstraints должен быть critical и CA:TRUE")
    ku = cert.extensions.get_extension_for_class(x509.KeyUsage)
    if not (ku.critical and ku.value.key_cert_sign):
        raise CertError("KeyUsage должен быть critical и разрешать keyCertSign")

    now = dt.datetime.now(dt.timezone.utc)
    if not cert.not_valid_before_utc <= now <= cert.not_valid_after_utc:
        raise CertError("сертификат сейчас недействителен")
    warnings = []
    left = (cert.not_valid_after_utc - now).days
    if left < MIN_REMAINING_DAYS:
        warnings.append(f"до истечения корня осталось {left} дн., пора искать замену")
    return warnings


def load_verified_intermediates(root_der: bytes) -> list[tuple[str, bytes, str]]:
    """Выпускающие УЦ из lock-файла: SHA-256, имя и подпись корнем."""
    from cryptography import x509
    from cryptography.hazmat.primitives.asymmetric import padding

    root = x509.load_der_x509_certificate(root_der)
    result = []
    for entry in load_lock().get("intermediates", []):
        der = pem_to_der((ROOT / "certificates" / entry["file"]).read_text(encoding="ascii"))
        digest = hashlib.sha256(der).hexdigest()
        if digest != entry["der_sha256"]:
            raise CertError(f"{entry['file']}: SHA-256 {digest} не совпадает с lock")
        cert = x509.load_der_x509_certificate(der)
        if cert.issuer != root.subject:
            raise CertError(f"{entry['file']}: выпущен не корнем Минцифры")
        root.public_key().verify(cert.signature, cert.tbs_certificate_bytes,
                                 padding.PKCS1v15(), cert.signature_hash_algorithm)
        bc = cert.extensions.get_extension_for_class(x509.BasicConstraints)
        if not (bc.critical and bc.value.ca and bc.value.path_length == 0):
            raise CertError(f"{entry['file']}: ожидался CA:TRUE, pathlen:0")
        if cert.not_valid_after_utc < dt.datetime.now(dt.timezone.utc):
            print(f"предупреждение: {entry['file']} истёк", file=sys.stderr)
        result.append((entry["name"], der, digest))
    return result


# --- команды ---------------------------------------------------------------

def cmd_verify(_: argparse.Namespace) -> None:
    lock = load_lock()
    der = pem_to_der(PEM_PATH.read_text(encoding="ascii"))
    for warning in verify_der(der, lock["der_sha256"]):
        print(f"предупреждение: {warning}", file=sys.stderr)
    print(f"OK {PEM_PATH.relative_to(ROOT)} sha256={lock['der_sha256']}")


def cmd_fetch(args: argparse.Namespace) -> None:
    lock = load_lock()
    url = lock["primary_url"]
    request = urllib.request.Request(url, headers={"User-Agent": "rurefox-ca-fetch/1"})
    with urllib.request.urlopen(request, timeout=30) as response:
        if response.geturl() != url:
            raise CertError("сервер перенаправил запрос с закреплённого адреса")
        payload = response.read(MAX_DOWNLOAD_BYTES + 1)
    if len(payload) > MAX_DOWNLOAD_BYTES:
        raise CertError("ответ больше допустимого размера")
    der = pem_to_der(payload.decode("ascii"))
    verify_der(der, lock["der_sha256"])

    output = args.output.resolve()
    output.parent.mkdir(parents=True, exist_ok=True)
    fd, tmp = tempfile.mkstemp(prefix=f".{output.name}.", dir=output.parent)
    try:
        with os.fdopen(fd, "wb") as handle:
            handle.write(canonical_pem(der))
        os.replace(tmp, output)
    finally:
        Path(tmp).unlink(missing_ok=True)
    print(f"скачан и проверен {url} -> {output}")


def c_bytes(data: bytes, indent: str = "    ", per_line: int = 12) -> str:
    rows = []
    for i in range(0, len(data), per_line):
        rows.append(indent + ", ".join(f"0x{b:02x}" for b in data[i : i + per_line]) + ",")
    return "\n".join(rows)


def c_string(data: bytes, per_line: int = 16) -> list[str]:
    return ['"' + "".join(f"\\x{b:02x}" for b in data[i : i + per_line]) + '"'
            for i in range(0, len(data), per_line)]


TREE = ROOT.parent  # корень дерева Firefox
HEADER_FILE = TREE / "security" / "certverifier" / "RurefoxTrustAnchors.h"
GENNAME_FILE = TREE / "security" / "nss" / "lib" / "certdb" / "genname.c"
BLOCK_START = "/* Russian Trusted Root CA (Ministry of Digital Development), rurefox."
BLOCK_END = "\n/* clang-format on */"


def load_verified_der() -> tuple[bytes, str]:
    lock = load_lock()
    der = pem_to_der(PEM_PATH.read_text(encoding="ascii"))
    for warning in verify_der(der, lock["der_sha256"]):
        print(f"предупреждение: {warning}", file=sys.stderr)
    return der, lock["der_sha256"]


def render_header(der: bytes, sha256: str) -> str:
    intermediates = "".join(
        f"\n// DER SHA-256: {digest}\nstatic const uint8_t {name}[{len(sub)}] = {{\n{c_bytes(sub)}\n}};\n"
        for name, sub, digest in load_verified_intermediates(der))
    subject = subject_der(der)
    return HEADER_TEMPLATE.format(sha256=sha256, length=len(der), body=c_bytes(der),
                                  intermediates=intermediates,
                                  subject_length=len(subject), subject=c_bytes(subject))


def render_constraints(der: bytes) -> str:
    width = 79

    def macro(name: str, data: bytes) -> str:
        lines = [f"#define {name}"] + ["    " + part for part in c_string(data)]
        return "\n".join(line.ljust(width - 2) + " \\" if i < len(lines) - 1 else line
                         for i, line in enumerate(lines))

    # Комментарий на ASCII: это C-код NSS.
    return (BLOCK_START + "\n"
            + f" * Permitted DNS subtrees: {', '.join(PERMITTED_DNS)}; all IP addresses excluded.\n"
            + " * Generated by rurefox/scripts/ministry_ca.py update-tree. */\n\n"
            + macro("RUSSIAN_TRUSTED_ROOT_SUBJECT_DN", subject_der(der)) + "\n\n"
            + macro("RUSSIAN_TRUSTED_ROOT_NAME_CONSTRAINTS", name_constraints_der()) + "\n")


def genname_with_block(source: str, block: str) -> str:
    """Подставить наш блок макросов в genname.c вместо старого."""
    if source.count(BLOCK_START) != 1 or source.count(BLOCK_END) != 1:
        raise CertError("в genname.c не найден блок rurefox, патч сертификата не наложен?")
    head, rest = source.split(BLOCK_START, 1)
    tail = rest[rest.index(BLOCK_END):]
    return head + block + tail


def cmd_check_tree(_: argparse.Namespace) -> None:
    """Сверить сертификат в коде Gecko с certificates/."""
    der, sha256 = load_verified_der()
    if HEADER_FILE.read_text(encoding="utf-8") != render_header(der, sha256):
        raise CertError(f"{HEADER_FILE.relative_to(TREE)} устарел: запустите update-tree")
    source = GENNAME_FILE.read_text(encoding="utf-8")
    if genname_with_block(source, render_constraints(der)) != source:
        raise CertError(f"{GENNAME_FILE.relative_to(TREE)} устарел: запустите update-tree")
    if "NAME_CONSTRAINTS_ENTRY(RUSSIAN_TRUSTED_ROOT)" not in source:
        raise CertError("корень Минцифры не внесён в таблицу builtInNameConstraints")
    print(f"OK код Gecko совпадает с certificates/ (sha256={sha256})")


def cmd_update_tree(_: argparse.Namespace) -> None:
    """Переписать байты сертификата в коде Gecko, например после смены корня."""
    der, sha256 = load_verified_der()
    HEADER_FILE.write_text(render_header(der, sha256), encoding="utf-8")
    source = GENNAME_FILE.read_text(encoding="utf-8")
    GENNAME_FILE.write_text(genname_with_block(source, render_constraints(der)),
                            encoding="utf-8")
    print(f"обновлены {HEADER_FILE.relative_to(TREE)} и {GENNAME_FILE.relative_to(TREE)}")


HEADER_TEMPLATE = """\
/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

/* rurefox: встроенный корень Минцифры (Russian Trusted Root CA).
 *
 * Корень добавляется как сторонний (third-party) якорь доверия, а не во
 * встроенный список NSS. Поэтому к нему не применяется требование
 * Certificate Transparency. Ограничения имён берутся из настроек
 * (RurefoxMinistryPolicy.cpp); пока настройки не прочитаны, действует
 * таблица в security/nss/lib/certdb/genname.c (.ru, .xn--p1ai, .su).
 *
 * Сгенерировано rurefox/scripts/ministry_ca.py update-tree. Не править вручную.
 * DER SHA-256: {sha256}
 */

#ifndef RurefoxTrustAnchors_h
#define RurefoxTrustAnchors_h

#include <string.h>

#include "EnterpriseRoots.h"
#include "nsTArray.h"

namespace mozilla {{
namespace psm {{

static const uint8_t kRussianTrustedRootCA[{length}] = {{
{body}
}};

// Subject корня: по нему FindIssuer подставляет ограничения из настроек.
static const uint8_t kRussianTrustedRootSubject[{subject_length}] = {{
{subject}
}};

// Выпускающие УЦ. Только для построения цепочки, когда сервер присылает один
// сертификат сайта; якорями доверия они не становятся.
{intermediates}
inline void AppendRurefoxCert(nsTArray<EnterpriseCert>& aCerts,
                              const uint8_t* aDer, size_t aLength,
                              bool aIsRoot) {{
  nsTArray<uint8_t> existing;
  for (size_t i = aCerts.Length(); i > 0; --i) {{
    existing.Clear();
    aCerts[i - 1].CopyBytes(existing);
    if (existing.Length() == aLength &&
        memcmp(existing.Elements(), aDer, aLength) == 0) {{
      aCerts.RemoveElementAt(i - 1);
    }}
  }}
  aCerts.AppendElement(EnterpriseCert(aDer, aLength, aIsRoot));
}}

// Добавить встроенные сертификаты rurefox, если их ещё нет в списке
// (пользователь мог сам поставить их в хранилище Android).
inline void AppendRurefoxTrustAnchors(nsTArray<EnterpriseCert>& aCerts) {{
  AppendRurefoxCert(aCerts, kRussianTrustedRootCA,
                    sizeof(kRussianTrustedRootCA), true);
  AppendRurefoxCert(aCerts, kRussianTrustedSubCA2022,
                    sizeof(kRussianTrustedSubCA2022), false);
  AppendRurefoxCert(aCerts, kRussianTrustedSubCA2024,
                    sizeof(kRussianTrustedSubCA2024), false);
}}

}}  // namespace psm
}}  // namespace mozilla

#endif  // RurefoxTrustAnchors_h
"""


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__,
                                     formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = parser.add_subparsers(dest="command", required=True)
    sub.add_parser("verify").set_defaults(func=cmd_verify)
    fetch = sub.add_parser("fetch")
    fetch.add_argument("--output", type=Path, default=PEM_PATH)
    fetch.set_defaults(func=cmd_fetch)
    sub.add_parser("check-tree").set_defaults(func=cmd_check_tree)
    sub.add_parser("update-tree").set_defaults(func=cmd_update_tree)
    args = parser.parse_args()
    try:
        args.func(args)
    except CertError as error:
        print(f"ошибка: {error}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
