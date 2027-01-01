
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

import java.util.Map;

import rjc.table.view.TableView;
import rjc.table.view.axis.TableAxis;

/*************************************************************************************************/
/******************** UndoCommand for resizing all columns or rows + default *********************/
/*************************************************************************************************/

public class CommandResizeAll extends AbstractViewCommand implements ICommandResize
{
  private final String              m_text;        // text describing command
  private final Map<Integer, Short> m_nonDefaults; // map of data-indexes with not-default size
  private final int                 m_oldDefault;  // old default size
  private int                       m_newDefault;  // new default size

  /**************************************** constructor ******************************************/
  public CommandResizeAll( TableView view, TableAxis axis )
  {
    // prepare resize all command
    super( view, axis );

    // get old default size and exceptions before resizing starts
    m_oldDefault = axis.getDefaultNominalSize();
    m_nonDefaults = axis.getNonDefaultIndexes();
    m_text = withViewLabel( "Resized all " + ( isColumnAxis() ? "columns" : "rows" ) );
  }

  /***************************************** setNewSize ******************************************/
  @Override
  public void setNewSize( int size )
  {
    // set command new size
    m_newDefault = size;
  }

  /******************************************* redo **********************************************/
  @Override
  protected void redo( TableView view )
  {
    // set all sizes on the live view's axis to the new default
    TableAxis axis = getAxis( view );
    axis.setDefaultNominalSize( m_newDefault );
    axis.resetSizeOfAll();
    view.redraw();
  }

  /******************************************* undo **********************************************/
  @Override
  protected void undo( TableView view )
  {
    // restore the old default and exact size exceptions without changing visibility
    TableAxis axis = getAxis( view );
    axis.setDefaultNominalSize( m_oldDefault );
    axis.restoreNominalSizes( m_nonDefaults );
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