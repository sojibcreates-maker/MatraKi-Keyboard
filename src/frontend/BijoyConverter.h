// BijoyConverter.h
#pragma once
#include <QByteArray>
#include <QString>

namespace matraki {
QString bijoyToUnicode(const QString &bijoy, bool nfc = true);
QString unicodeToBijoy(const QString &unicode);
QString decodeCp1252(const QByteArray &raw); // legacy .txt bytes -> QString
}
