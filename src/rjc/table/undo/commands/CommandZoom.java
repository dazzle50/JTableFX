/**************************************************************************
 *  Copyright (C) 2026 by Richard Crook                                   *
 *  https://github.com/dazzle50/JTableFX                                  *
 *                                                                        *
 *  This program is free software: you can redistribute it and/or modify  *
 *  it under the terms of the GNU General Public License as published by  *
 *  the Free Software Foundation, either version 3 of the License, or     *
 *  (at your option) any later version.                                   *
 *                                                                        *
 *  This program is distributed in the hope that it will be useful,       *
 *  but WITHOUT ANY WARRANTY; without even the implied warranty of        *
 *  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the         *
 *  GNU General Public License for more details.                          *
 *                                                                        *
 *  You should have received a copy of the GNU General Public License     *
 *  along with this program.  If not, see http://www.gnu.org/licenses/    *
 **************************************************************************/

package rjc.table.undo.commands;

import rjc.table.view.TableView;

/*************************************************************************************************/
/*************************** UndoCommand for table view zoom in or out ***************************/
/*************************************************************************************************/

public class CommandZoom extends AbstractViewCommand
{
  private final double m_oldZoom; // old zoom setting
  private double       m_newZoom; // new zoom setting
  private String       m_text;    // text describing command

  /**************************************** constructor ******************************************/
  public CommandZoom( TableView view, double oldZoom, double newZoom )
  {
    // prepare zoom command
    super( view );
    m_oldZoom = oldZoom;
    m_newZoom = newZoom;
  }

  /******************************************* setZoom *******************************************/
  public void setZoom( double zoom )
  {
    // update command new zoom
    if ( m_newZoom != zoom )
    {
      m_newZoom = zoom;
      m_text = null;
    }
  }

  /******************************************* getView *******************************************/
  public TableView getView()
  {
    // a zoom command can merge only while its target view is live
    return getLiveView();
  }

  /******************************************* redo **********************************************/
  @Override
  protected void redo( TableView view )
  {
    // apply the new zoom to the live view
    view.getZoom().set( m_newZoom );
  }

  /******************************************* undo **********************************************/
  @Override
  protected void undo( TableView view )
  {
    // restore the zoom saved before the first application
    view.getZoom().set( m_oldZoom );
  }

  /******************************************* text **********************************************/
  @Override
  public String text()
  {
    // use the captured view label and rebuild the text after a merge
    if ( m_text == null )
    {
      if ( getViewId() == null )
        m_text = "Zoom " + Math.round( m_newZoom * 100 ) + "%";
      else
        m_text = getViewId() + " zoom " + Math.round( m_newZoom * 100 ) + "%";
    }

    return m_text;
  }
}