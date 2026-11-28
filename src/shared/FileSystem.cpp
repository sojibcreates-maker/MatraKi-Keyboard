/*
 *  MatraKi Keyboard
 *  Copyright (C) 2016 Muhammad Mominul Huque <mominul2082@gmail.com>
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  This program is distributed in the hope that it will be useful,
 *  but WITHOUT ANY WARRANTY; without even the implied warranty of
 *  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *  GNU General Public License for more details.
 *
 *  You should have received a copy of the GNU General Public License
 *  along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

#include "FileSystem.h"
#include <QCoreApplication>
#include <QFileInfo>

namespace {
QString resolveDataDir() {
    const QString envDir = environmentVariable("MATRAKI_DATA_DIR", QString());
    if (!envDir.isEmpty() && QDir(envDir).exists()) {
        return QDir(envDir).absolutePath();
    }

    if (QCoreApplication::instance()) {
        const QString appDir = QCoreApplication::applicationDirPath();
        const QStringList candidates = {
            appDir + "/data",
            appDir + "/../Resources/data",
            appDir + "/../share/matraki-keyboard/data",
            appDir + "/../../data"
        };
        for (const QString &cand : candidates) {
            if (QFileInfo::exists(cand + "/dictionary.json") || QDir(cand).exists()) {
                return QDir(cand).absolutePath();
            }
        }
    }

    return QStringLiteral("/usr/share/matraki-keyboard/data");
}

QString resolveLayoutsDir() {
    const QString dataDir = resolveDataDir();
    if (QFileInfo::exists(dataDir + "/avrophonetic.json")) {
        return dataDir;
    }
    const QString siblingLayouts = QDir(dataDir + "/../layouts").absolutePath();
    if (QDir(siblingLayouts).exists()) {
        return siblingLayouts;
    }
    return QStringLiteral("/usr/share/matraki-keyboard/layouts");
}
} // namespace

QString LayoutsFilePath() {
    return resolveLayoutsDir();
}

QString AvroPhoneticLayoutPath() {
    return resolveLayoutsDir() + "/avrophonetic.json";
}

QString DatabasePath() {
    return resolveDataDir();
}

QString DictionaryPath() {
    return resolveDataDir() + "/dictionary.json";
}

QString SuffixDictPath() {
    return resolveDataDir() + "/suffix.json";
}

QString RegexDictPath() {
    return resolveDataDir() + "/regex.json";
}

QString AutoCorrectFilePath() {
    return resolveDataDir() + "/autocorrect.json";
}

QString environmentVariable(const char *varName, const QString &defaultValue)
{
    QByteArray value = qgetenv(varName);
    if (value.isNull())
        return defaultValue;
    return QString::fromLocal8Bit(value);
}

/// Copy the `fileName` from `src` to `dst`.
/// This function overwrites if the file already exists in the destination.
bool migrateFile(const QString &fileName, const QDir &src, const QDir &dst) {
    QString srcFile = src.filePath(fileName);
    QString dstFile = dst.filePath(fileName);
    
    if(QFile::exists(srcFile) && QFile::exists(dstFile)) {
        QFile::remove(dstFile);
    }

    return QFile::copy(srcFile, dstFile);
}
