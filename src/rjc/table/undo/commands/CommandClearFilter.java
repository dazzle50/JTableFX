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
import java.util.List;
import java.util.Map;

import rjc.table.view.TableView;
import rjc.table.view.axis.FilterCondition;
import rjc.table.view.axis.TableAxis;

/*************************************************************************************************/
/***************** Undo command for clearing filters and recalculating visibility ****************/
/*************************************************************************************************/

public final class CommandClearFilter extends AbstractViewCommand
{
  private final int                                 m_header;        // source header data index, or INVALID for all
  private final Map<Integer, List<FilterCondition>> m_columnGroups;  // detached groups on column headers
  private final Map<Integer, List<FilterCondition>> m_rowGroups;     // detached groups on row headers
  private final BitSet                              m_columnChanges; // changed column data indexes
  private final BitSet                              m_rowChanges;    // changed row data indexes
  private final String                              m_text;          // description for undo/redo UI

  /***************************************** constructor *****************************************/
  public CommandClearFilter( TableView view, TableAxis source, int header, BitSet columnChanges, BitSet rowChanges )
  {
    // capture the groups in scope and commit only after both axes accept the prepared changes
    super( view, source );
    m_header = header;
    m_columnChanges = (BitSet) columnChanges.clone();
    m_rowChanges = (BitSet) rowChanges.clone();
    if ( header != TableAxis.INVALID && ( source == null || header < 0 || header >= source.getCount() ) )
      throw new IndexOutOfBoundsException( "Invalid filter header " + header );

    String kind = isColumnAxis() ? "column" : "row";
    m_text = withViewLabel( source == null ? "Clear all filters"
        : header == TableAxis.INVALID ? "Clear all " + kind + " filters"
            : "Clear filter on " + kind + " " + ( header + 1 ) );

    if ( view.isDisposed() )
    {
      m_columnGroups = Map.of();
      m_rowGroups = Map.of();
      return;
    }

    var columns = view.getColumnsAxis();
    var rows = view.getRowsAxis();
    boolean clearColumns = ( source == null || source == columns ) && hasGroups( columns );
    boolean clearRows = ( source == null || source == rows ) && hasGroups( rows );
    if ( ( !clearColumns && !m_rowChanges.isEmpty() ) || ( !clearRows && !m_columnChanges.isEmpty() ) )
      throw new IllegalArgumentException( "Visibility changes require a filter group on the opposite axis" );

    validateChanges( view );
    m_columnGroups = clearColumns ? columns.detachFilters( m_header ) : Map.of();
    m_rowGroups = clearRows ? rows.detachFilters( m_header ) : Map.of();
    if ( isValid() )
      toggleAndRedraw( view );
  }

  /****************************************** hasGroups ******************************************/
  private boolean hasGroups( TableAxis axis )
  {
    // check only the groups selected for clearing on this source axis
    return m_header == TableAxis.INVALID ? axis.hasFilters() : axis.hasFilter( m_header );
  }

  /**************************************** validateChanges **************************************/
  private void validateChanges( TableView view )
  {
    // reject an invalid mask on either axis before touching criteria or visibility
    view.getColumnsAxis().validateVisibilityChanges( m_columnChanges );
    view.getRowsAxis().validateVisibilityChanges( m_rowChanges );
  }

  /**************************************** toggleAndRedraw **************************************/
  private void toggleAndRedraw( TableView view )
  {
    // replay exact visibility changes and refresh funnels even when both masks are empty
    view.getColumnsAxis().toggleVisibility( m_columnChanges );
    view.getRowsAxis().toggleVisibility( m_rowChanges );
    view.redraw();
  }

  /******************************************** redo *********************************************/
  @Override
  protected void redo( TableView view )
  {
    // clear only the directions with saved groups, then replay the original visibility changes
    if ( !isValid() )
      return;
    validateChanges( view );
    if ( !m_columnGroups.isEmpty() )
      view.getColumnsAxis().discardFilters( m_columnGroups.keySet() );
    if ( !m_rowGroups.isEmpty() )
      view.getRowsAxis().discardFilters( m_rowGroups.keySet() );
    toggleAndRedraw( view );
  }

  /******************************************** undo *********************************************/
  @Override
  protected void undo( TableView view )
  {
    // restore both directions together using the saved criteria and visibility masks
    if ( !isValid() )
      return;
    validateChanges( view );
    var columns = view.getColumnsAxis();
    var rows = view.getRowsAxis();
    columns.validateFilterRestore( m_columnGroups );
    rows.validateFilterRestore( m_rowGroups );
    columns.restoreFilters( m_columnGroups );
    rows.restoreFilters( m_rowGroups );
    toggleAndRedraw( view );
  }

  /******************************************** text *********************************************/
  @Override
  public String text()
  {
    // identify the scope captured for this clear
    return m_text;
  }

  /******************************************* isValid *******************************************/
  @Override
  public boolean isValid()
  {
    // a criteria change is recordable even when visibility stays the same
    return !m_columnGroups.isEmpty() || !m_rowGroups.isEmpty();
  }
}
