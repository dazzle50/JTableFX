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
import java.util.Objects;

import rjc.table.view.TableView;
import rjc.table.view.axis.FilterCondition;
import rjc.table.view.axis.TableAxis;

/*************************************************************************************************/
/*********************** Undo command for applying one filter condition **************************/
/*************************************************************************************************/

public final class CommandFilter extends AbstractViewCommand
{
  private final int             m_header;    // source header data index
  private final FilterCondition m_condition; // occurrence added by the command
  private final BitSet          m_changes;   // changed data indexes on the opposite axis
  private final String          m_text;      // description for undo/redo UI

  /***************************************** constructor *****************************************/
  public CommandFilter( TableView view, TableAxis source, int header, FilterCondition condition, BitSet changes )
  {
    // capture the prepared condition and visibility mask, then apply them once
    super( view, Objects.requireNonNull( source ) );
    m_header = Objects.checkIndex( header, source.getCount() );
    m_condition = Objects.requireNonNull( condition );
    m_changes = (BitSet) changes.clone();
    m_text = withViewLabel( "Filter by " + ( isColumnAxis() ? "column " : "row " ) + ( header + 1 ) );
    redo();
  }

  /******************************************** redo *********************************************/
  @Override
  protected void redo( TableView view )
  {
    // append the saved occurrence and replay visibility without consulting the model
    var source = getAxis( view );
    var target = isColumnAxis() ? view.getRowsAxis() : view.getColumnsAxis();
    Objects.checkIndex( m_header, source.getCount() );
    target.validateVisibilityChanges( m_changes );
    source.appendFilter( m_header, m_condition );
    target.toggleVisibility( m_changes );
    view.redraw();
  }

  /******************************************** undo *********************************************/
  @Override
  protected void undo( TableView view )
  {
    // ordered history leaves this command's occurrence at the end of its group
    var source = getAxis( view );
    var target = isColumnAxis() ? view.getRowsAxis() : view.getColumnsAxis();
    target.validateVisibilityChanges( m_changes );
    source.removeLastFilter( m_header );
    target.toggleVisibility( m_changes );
    view.redraw();
  }

  /******************************************** text *********************************************/
  @Override
  public String text()
  {
    // describe the source header even when no visibility changed
    return m_text;
  }
}
