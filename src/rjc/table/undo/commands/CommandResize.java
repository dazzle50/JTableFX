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

import java.util.HashMap;

import rjc.table.HashSetInt;
import rjc.table.Utils;
import rjc.table.view.TableView;
import rjc.table.view.axis.IndexSize;
import rjc.table.view.axis.TableAxis;

/*************************************************************************************************/
/******************* UndoCommand for resizing columns widths or rows heights *********************/
/*************************************************************************************************/

public class CommandResize extends AbstractViewCommand implements ICommandResize
{
  private final HashMap<Integer, Short> m_oldSizes; // data-index to old size map
  private int                           m_newSize;  // new size
  private final String                  m_text;     // text describing command

  /**************************************** constructor ******************************************/
  public CommandResize( TableView view, TableAxis axis, HashSetInt viewIndexes )
  {
    // prepare resize command
    super( view, axis );

    // populate map of data indexes being resized to their old sizes
    m_oldSizes = new HashMap<>();
    HashSetInt.IntIterator iter = viewIndexes.iterator();
    while ( iter.hasNext() )
    {
      int dataIndex = axis.getDataIndex( iter.next() );
      short size = axis.getNominalSize( dataIndex );
      m_oldSizes.put( dataIndex, size );
    }
    int count = m_oldSizes.size();
    m_text = withViewLabel( "Resized " + count + ( isColumnAxis() ? " column" : " row" ) + ( count == 1 ? "" : "s" ) );
  }

  /***************************************** setNewSize ******************************************/
  @Override
  public void setNewSize( int nominalSize )
  {
    // keep the size positive and below the default sentinel so resizing cannot change visibility
    m_newSize = Utils.clamp( nominalSize, 1, IndexSize.DEFAULT - 1 );
  }

  /******************************************* redo **********************************************/
  @Override
  protected void redo( TableView view )
  {
    // resize the saved items on the live view's axis
    TableAxis axis = getAxis( view );
    for ( Integer index : m_oldSizes.keySet() )
      axis.setNominalSize( index, m_newSize );

    view.redraw();
  }

  /******************************************* undo **********************************************/
  @Override
  protected void undo( TableView view )
  {
    // restore saved magnitudes and default markers without changing visibility
    getAxis( view ).restoreNominalSizes( m_oldSizes );
    view.redraw();
  }

  /******************************************* text **********************************************/
  @Override
  public String text()
  {
    // return the saved description independently of the view
    return m_text;
  }

}