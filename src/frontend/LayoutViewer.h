/*
 *  MatraKi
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

#ifndef LAYOUTVIEWER_H
#define LAYOUTVIEWER_H

#include <QDialog>
#include <QPixmap>
#include "Layout.h"

namespace Ui {
class LayoutViewer;
}

class QImage;

class AboutLayoutDialog;

class LayoutViewer : public QDialog {
Q_OBJECT

public:
  explicit LayoutViewer(QWidget *parent = nullptr);

  ~LayoutViewer() override;

  void refreshLayoutViewer();

  void showLayoutInfoDialog();

public slots:
  void applyTheme();

protected:
  void closeEvent(QCloseEvent *event) override;
  void showEvent(QShowEvent *event) override;
  void resizeEvent(QResizeEvent *event) override;

private slots:

  void on_btnCloseIcon_clicked();

  void on_buttonAboutLayout_clicked();

  void on_viewNormal_clicked();

  void on_viewAltGr_clicked();

private:
  Ui::LayoutViewer *ui;

  AboutLayoutDialog *aboutDialog;
  QImage image;
  LayoutDesc desc;
  QByteArray image0, image1;

  QByteArray decodeAndDecompress(QByteArray &data);

  /* Show a chart; it is fitted to the window (never upscaled past its
     design size) and re-fitted when the window is resized. */
  void setChart(const QPixmap &source);
  void fitChart();
  QPixmap chart_;
  bool sized_ = false;
};

#endif // LAYOUTVIEWER_H
