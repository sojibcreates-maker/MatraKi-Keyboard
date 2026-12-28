/* From
 * https://github.com/nuttyartist/notes
 * MPL 2.0
 */

#include "SingleInstance.h"

SingleInstance::SingleInstance(QObject *parent)
    : QObject(parent) {
  connect(&m_server, &QLocalServer::newConnection, this, [this]() {
    while (QLocalSocket *peer = m_server.nextPendingConnection()) {
      peer->disconnectFromServer();
      peer->deleteLater();
    }
    emit newInstance();
  });
}

void SingleInstance::listen(QString name) {
  m_server.removeServer(name);
  m_server.listen(name);
}

bool SingleInstance::hasPrevious(QString name) {
  QLocalSocket socket;
  socket.connectToServer(name, QLocalSocket::ReadOnly);

  /* A local pipe either exists or it does not; never stall start-up for
     the default 30 seconds. */
  return socket.waitForConnected(500);
}
