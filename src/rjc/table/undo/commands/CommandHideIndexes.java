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

import rjc.table.HashSetInt;
import rjc.table.undo.IUndoCommand;
import rjc.table.view.TableView;
import rjc.table.view.axis.TableAxis;

/*************************************************************************************************/
/******************** UndoCommand for hiding columns or rows on a table-view *********************/
/*************************************************************************************************/

/**
 * Undoable command for hiding columns or rows in a table view.
 *
 * @see IUndoCommand
 * @see TableView
 * @see TableAxis
 */
public class CommandHideIndexes extends AbstractViewCommand
{
  private final HashSetInt m_indexes; // data-indexes actually hidden
  private final String     m_text;    // description for undo/redo UI

  /**************************************** constructor ******************************************/
  /**
   * Creates and executes a manual hide command for the visible indexes in the supplied set.
   *
   * @param view        the table view
   * @param axis        the axis on which to hide
   * @param viewIndexes the set of view indices to hide
   */
  public CommandHideIndexes( TableView view, TableAxis axis, HashSetInt viewIndexes )
  {
    // collect visible candidates without changing the reason for indexes already hidden
    super( view, axis );
    HashSetInt dataIndexes = new HashSetInt( viewIndexes.size() );
    var it = viewIndexes.iterator();
    while ( !view.isDisposed() && it.hasNext() )
    {
      int index = it.next();
      if ( axis.isVisible( index ) )
        dataIndexes.add( axis.getDataIndex( index ) );
    }

    m_indexes = dataIndexes.isEmpty() ? null : axis.hide( dataIndexes );
    int count = m_indexes == null ? 0 : m_indexes.size();
    m_text = withViewLabel( "Hide " + count + ( isColumnAxis() ? " column" : " row" ) + ( count == 1 ? "" : "s" ) );
    if ( !view.isDisposed() )
      view.redraw();
  }

  /******************************************* redo **********************************************/
  /**
   * Reapplies the manual hide operation.
   */
  @Override
  protected void redo( TableView view )
  {
    // hide the indexes originally changed by this command
    if ( !isValid() )
      return;
    getAxis( view ).hide( m_indexes );
    view.redraw();
  }

  /******************************************* undo **********************************************/
  /**
   * Reverses the manual hide operation.
   */
  @Override
  protected void undo( TableView view )
  {
    // reveal the indexes originally changed by this command
    if ( !isValid() )
      return;
    getAxis( view ).unhide( m_indexes );
    view.redraw();
  }

  /******************************************* text **********************************************/
  /**
   * Returns a description of this command for undo/redo UI.
   *
   * @return command description
   */
  @Override
  public String text()
  {
    // return the description captured when indexes were hidden
    return m_text;
  }

  /******************************************* isValid *******************************************/
  /**
   * Checks if this command is valid.
   *
   * @return {@code true} if at least one index was hidden
   */
  @Override
  public boolean isValid()
  {
    // record only actual visibility changes
    return m_indexes != null;
  }

}
