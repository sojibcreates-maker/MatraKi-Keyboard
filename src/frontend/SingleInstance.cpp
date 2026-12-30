/* From
 * https://github.com/nuttyartist/notes
 * MPL 2.0
 */

#include "SingleInstance.h"

SingleInstance::SingleInstance(QObject *parent)
    : QObject(parent) {
  connect(&m_server, &QLocalServer::newConnection, this, [this]() {
    while (QLocalSocket *peer = m_server.nextPendingConnection()) {
      /* The sender writes its command right after connecting. */
      if (peer->bytesAvailable() <= 0) peer->waitForReadyRead(300);
      const QString message = QString::fromUtf8(peer->readAll()).trimmed();
      peer->disconnectFromServer();
      peer->deleteLater();
      if (message.isEmpty()) emit newInstance();
      else emit messageReceived(message);
    }
  });
}

void SingleInstance::listen(QString name) {
  m_server.removeServer(name);
  m_server.listen(name);
}

bool SingleInstance::hasPrevious(QString name, const QString &message) {
  QLocalSocket socket;
  socket.connectToServer(name, QLocalSocket::ReadWrite);

  /* A local pipe either exists or it does not; never stall start-up for
     the default 30 seconds. */
  if (!socket.waitForConnected(500)) return false;
  if (!message.isEmpty()) {
    socket.write(message.toUtf8());
    socket.flush();
    socket.waitForBytesWritten(500);
  }
  socket.disconnectFromServer();
  return true;
}
