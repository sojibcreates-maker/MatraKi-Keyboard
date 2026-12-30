/* From
 * https://github.com/nuttyartist/notes
 * MPL 2.0
 *
 * 1.6.3: a second launch can pass a command (matraki-gui --voice, --osk,
 * --settings, --toggle …) to the running copy, so desktop shortcuts work
 * where an app cannot grab global keys (Wayland).
 */

#ifndef SINGLEINSTANCE_H
#define SINGLEINSTANCE_H

#include <QObject>
#include <QLocalServer>
#include <QLocalSocket>

class SingleInstance : public QObject {
Q_OBJECT
public:
  explicit SingleInstance(QObject *parent = nullptr);

  void listen(QString name);

  /* Connects to a running copy and hands it @message (may be empty). */
  bool hasPrevious(QString name, const QString &message = QString());

signals:

  void newInstance();
  void messageReceived(const QString &message);

private:
  QLocalSocket *m_socket;
  QLocalServer m_server;
};

#endif // SINGLEINSTANCE_H
