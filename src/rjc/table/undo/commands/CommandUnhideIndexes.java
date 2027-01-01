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

import java.util.BitSet;

import rjc.table.HashSetInt;
import rjc.table.view.TableView;
import rjc.table.view.axis.TableAxis;

/*************************************************************************************************/
/**************** UndoCommand for unhiding hidden columns or rows on a table-view ****************/
/*************************************************************************************************/

public class CommandUnhideIndexes extends AbstractViewCommand
{
  private final HashSetInt m_indexes;               // data-indexes being shown
  private final BitSet     m_manual = new BitSet(); // revealed indexes previously hidden manually
  private final BitSet     m_other  = new BitSet(); // revealed indexes previously hidden by another reason
  private final String     m_text;                  // text describing command

  /**************************************** constructor ******************************************/
  public CommandUnhideIndexes( TableView view, TableAxis axis, HashSetInt viewIndexes )
  {
    // prepare unhide command to show specified hidden indexes
    super( view, axis );

    // convert view indexes to data indexes and unhide them
    HashSetInt dataIndexes = new HashSetInt( viewIndexes.size() );
    var it = viewIndexes.iterator();
    while ( it.hasNext() )
    {
      int dataIndex = axis.getDataIndex( it.next() );
      dataIndexes.add( dataIndex );
      if ( axis.isManuallyHidden( dataIndex ) )
        m_manual.set( dataIndex );
    }

    m_indexes = view.isDisposed() ? null : axis.unhide( dataIndexes );
    if ( m_indexes != null )
      for ( int index : m_indexes.toArray() )
        if ( !m_manual.get( index ) )
          m_other.set( index );
    int count = m_indexes == null ? 0 : m_indexes.size();
    m_text = withViewLabel( "Unhide " + count + ( isColumnAxis() ? " column" : " row" ) + ( count == 1 ? "" : "s" ) );
    if ( !view.isDisposed() )
      view.redraw();
  }

  /******************************************* redo **********************************************/
  @Override
  protected void redo( TableView view )
  {
    // unhide the indexes
    if ( m_indexes == null )
      return;
    getAxis( view ).unhide( m_indexes );
    view.redraw();
  }

  /******************************************* undo **********************************************/
  @Override
  protected void undo( TableView view )
  {
    // restore manual and sign-only hiding together
    if ( m_indexes == null )
      return;
    getAxis( view ).restoreHidden( m_manual, m_other );
    view.redraw();
  }

  /******************************************* text **********************************************/
  @Override
  public String text()
  {
    // return the description captured when indexes were unhidden
    return m_text;
  }

  /******************************************* isValid *******************************************/
  @Override
  public boolean isValid()
  {
    // command is valid only if some indexes unhidden (indicated by m_indexes not null)
    return m_indexes != null;
  }

}
