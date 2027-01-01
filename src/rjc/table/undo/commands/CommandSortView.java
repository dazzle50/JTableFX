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

import rjc.table.data.TableData;
import rjc.table.undo.IUndoCommand;
import rjc.table.view.TableView;
import rjc.table.view.action.Sort;
import rjc.table.view.action.Sort.SortType;
import rjc.table.view.axis.TableAxis;

/*************************************************************************************************/
/***************** UndoCommand for sorting table-view by specified column or row *****************/
/*************************************************************************************************/

/**
 * Undoable command for sorting a table view by reordering axis mapping.
 * <p>
 * Reorders view presentation without modifying underlying data. Maintains
 * the mapping between view positions and data indices, enabling independent
 * sorting of what users see versus actual data storage order. Sort state is
 * recorded in {@link Sort#columnSort} or {@link Sort#rowSort} so the overlay
 * can display sort-direction indicators.
 *
 * @see IUndoCommand
 * @see TableView
 * @see TableAxis
 */
public class CommandSortView extends AbstractViewCommand
{
  private final int[]    m_oldOrder;      // data-indices order before sort
  private final int[]    m_newOrder;      // data-indices order after sort
  private final int      m_sortDataIndex; // data index of the column or row used as sort key
  private final SortType m_sortType;      // sort direction
  private SortType       m_previousSort;  // map value present before last redo(); NOTSORTED = absent
  private final String   m_text;          // captured description for undo/redo UI

  /**************************************** constructor ******************************************/
  /**
   * Creates and executes a view sorting command.
   * <p>
   * Converts view-order indices to data-order indices for tracking original
   * state, then immediately applies the sorted mapping via {@link #redo()}.
   *
   * @param view            the table view to reorder
   * @param axis            the axis (rows or columns) being sorted
   * @param beforeViewOrder array of view-indices representing current view positions
   * @param afterDataOrder  array of data-indices representing desired sorted order
   * @param sortDataIndex   data index of the column or row used as the sort key
   * @param sortType        the sort direction ({@code ASCENDING} or {@code DESCENDING})
   */
  public CommandSortView( TableView view, TableAxis axis, int[] beforeViewOrder, int[] afterDataOrder,
      int sortDataIndex, SortType sortType )
  {
    // keep the sort target weak while capturing the two index orders
    super( view, axis );
    m_oldOrder = new int[beforeViewOrder.length];
    for ( int i = 0; i < beforeViewOrder.length; i++ )
      m_oldOrder[i] = axis.getDataIndex( beforeViewOrder[i] );

    m_newOrder = afterDataOrder;
    m_sortDataIndex = sortDataIndex;
    m_sortType = sortType;

    // capture header text before the view or the sort key can disappear
    boolean sortedByColumn = !isColumnAxis();
    Object header = sortedByColumn ? view.getData().getValue( sortDataIndex, TableData.HEADER )
        : view.getData().getValue( TableData.HEADER, sortDataIndex );
    boolean ascending = sortType == SortType.ASCENDING;
    String arrow = sortedByColumn ? ( ascending ? "▲" : "▼" ) : ( ascending ? "◀" : "▶" );
    String label = header == null ? Integer.toString( sortDataIndex ) : header.toString();
    m_text = withViewLabel( "Sorted " + ( sortedByColumn ? "column " : "row " ) + label + " " + arrow );
    redo();
  }

  /********************************************** redo ********************************************/
  /**
   * Executes the sort operation and records sort state for overlay highlighting.
   * Captures the pre-existing map value so {@link #undo()} can restore it exactly.
   */
  @Override
  protected void redo( TableView view )
  {
    // capture the previous indicator before updating the live view's sort order
    var map = isColumnAxis() ? Sort.rowSort : Sort.columnSort;
    m_previousSort = map.get( view, m_sortDataIndex, SortType.NOTSORTED );

    // apply the post-sorted index mapping and record sort state
    getAxis( view ).setMapping( m_newOrder );
    map.put( view, m_sortDataIndex, m_sortType );
    view.redraw();
  }

  /********************************************** undo ********************************************/
  /**
   * Reverses the sort operation and restores the previous sort state in the overlay.
   * If no sort state existed before this command, the map entry is removed entirely.
   */
  @Override
  protected void undo( TableView view )
  {
    // restore the before-sort index mapping and restore previous map state
    var map = isColumnAxis() ? Sort.rowSort : Sort.columnSort;
    getAxis( view ).setMapping( m_oldOrder );
    if ( m_previousSort == SortType.NOTSORTED )
      map.remove( view, m_sortDataIndex );
    else
      map.put( view, m_sortDataIndex, m_previousSort );
    view.redraw();
  }

  /********************************************* text *********************************************/
  /**
   * Returns a description of this command for undo/redo UI.
   * <p>
   * Uses the captured sort-key header and view ID. Ascending column sorts use {@code ▲},
   * and ascending row sorts use {@code ◀}.
   *
   * @return command description
   */
  @Override
  public String text()
  {
    // return the saved description independently of the view and model
    return m_text;
  }

}