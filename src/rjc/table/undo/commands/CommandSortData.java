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

import java.util.Arrays;

import javafx.geometry.Orientation;
import rjc.table.data.IDataSwapColumns;
import rjc.table.data.IDataSwapRows;
import rjc.table.data.TableData;
import rjc.table.undo.IUndoCommand;
import rjc.table.view.action.Sort;
import rjc.table.view.action.Sort.SortType;
import rjc.table.view.axis.TableAxis;

/*************************************************************************************************/
/********************* UndoCommand for sorting columns or rows in table-data *********************/
/*************************************************************************************************/

/**
 * Undoable command for sorting columns or rows using minimal swaps.
 * <p>
 * Reorders data from old to new order via cycle decomposition, using the
 * mathematically optimal number of swaps. Both undo and redo are supported
 * by reversing the permutation direction. Sort state is recorded in
 * {@link Sort#columnSort} or {@link Sort#rowSort} so the overlay can display
 * sort-direction indicators. Axis state in all currently registered views of the model
 * follows each data swap, including during undo and redo.
 *
 * @see IUndoCommand
 * @see TableData
 * @see IDataSwapColumns
 * @see IDataSwapRows
 * @see TableAxis
 */
public class CommandSortData implements IUndoCommand
{
  private final TableData   m_data;          // table data to reorder
  private final Orientation m_orientation;   // HORIZONTAL for columns, VERTICAL for rows
  private final int[]       m_swaps;         // successive pairs of data slots to swap
  private final int         m_sortDataIndex; // data index of the column or row used as sort key
  private final SortType    m_sortType;      // sort direction
  private SortType          m_previousSort;  // map value present before last redo(); NOTSORTED = absent
  private final String      m_text;          // description captured before the sort key can change

  /***************************************** constructor *****************************************/
  /**
   * Creates and executes a column or row sorting command.
   *
   * @param data          the table data to reorder
   * @param orientation   {@code HORIZONTAL} for columns, {@code VERTICAL} for rows
   * @param beforeOrder   array of data-indices representing current positions
   * @param afterOrder    array of data-indices representing desired positions
   * @param sortDataIndex data index of the column or row used as the sort key
   * @param sortType      the sort direction ({@code ASCENDING} or {@code DESCENDING})
   */
  public CommandSortData( TableData data, Orientation orientation, int[] beforeOrder, int[] afterOrder,
      int sortDataIndex, SortType sortType )
  {
    // prepare sort command
    m_data = data;
    m_orientation = orientation;
    m_swaps = buildSwaps( beforeOrder, afterOrder );
    m_sortDataIndex = sortDataIndex;
    m_sortType = sortType;

    // save the header label so history remains readable after that header is deleted
    boolean rows = orientation == Orientation.VERTICAL;
    Object header = rows ? data.getValue( sortDataIndex, TableData.HEADER )
        : data.getValue( TableData.HEADER, sortDataIndex );
    boolean ascending = sortType == SortType.ASCENDING;
    String arrow = rows ? ( ascending ? "▲" : "▼" ) : ( ascending ? "◀" : "▶" );
    m_text = ( rows ? "Sort rows by " : "Sort columns by " )
        + ( header == null ? Integer.toString( sortDataIndex ) : header.toString() ) + " " + arrow;
    redo();
  }

  /********************************************* redo ********************************************/
  /**
   * Executes the sort operation and records sort state for overlay highlighting.
   * Captures the pre-existing map value so {@link #undo()} can restore it exactly.
   */
  @Override
  public void redo()
  {
    // record the indicator being replaced before applying the saved forward swaps
    var map = m_orientation == Orientation.VERTICAL ? Sort.columnSort : Sort.rowSort;

    // snapshot whatever is in the map before overwriting (NOTSORTED signals absent)
    m_previousSort = map.get( m_data, m_sortDataIndex, SortType.NOTSORTED );

    // apply permutation, record sort state, and signal data change
    DataSwaps.apply( m_data, m_orientation, m_swaps, false );
    map.put( m_data, m_sortDataIndex, m_sortType );
    m_data.signalTableChanged();
  }

  /********************************************* undo ********************************************/
  /**
   * Reverses the sort operation and restores the previous sort state in the overlay.
   * If no sort state existed before this command, the map entry is removed entirely.
   */
  @Override
  public void undo()
  {
    // reverse the original swap sequence and restore the previous indicator
    var map = m_orientation == Orientation.VERTICAL ? Sort.columnSort : Sort.rowSort;

    // revert sort, restore previous map state, and signal data change
    DataSwaps.apply( m_data, m_orientation, m_swaps, true );
    if ( m_previousSort == SortType.NOTSORTED )
      map.remove( m_data, m_sortDataIndex );
    else
      map.put( m_data, m_sortDataIndex, m_previousSort );
    m_data.signalTableChanged();
  }

  /******************************************** text *********************************************/
  /**
   * Returns a description of this command for undo/redo UI.
   * <p>
   * Returns the original sort-key label and direction arrow.
   *
   * @return command description
   */
  @Override
  public String text()
  {
    // use the captured label without reading a header at its former index
    return m_text;
  }

  /***************************************** buildSwaps ******************************************/
  /**
   * Records the minimum sequence of data-slot swaps that changes the visible subset from
   * {@code oldOrder} to {@code newOrder}.
   * <p>
   * The algorithm implicitly performs cycle decomposition. For each local position, it repeatedly
   * swaps the wanted data-index into place. A cycle of length {@code n} is therefore resolved with
   * {@code n - 1} swaps, which is optimal.
   *
   * @param oldOrder data-indices in their current order
   * @param newOrder data-indices in their desired order
   * @return flattened sequence of pairs of data slots to swap
   */
  private int[] buildSwaps( int[] oldOrder, int[] newOrder )
  {
    // validate orders before any model or view state changes
    if ( oldOrder.length != newOrder.length )
      throw new IllegalArgumentException( "Sort orders must have the same length" );
    if ( oldOrder.length == 0 )
      return new int[0];
    int count = m_orientation == Orientation.HORIZONTAL ? m_data.getColumnCount() : m_data.getRowCount();
    for ( int index : oldOrder )
      if ( index < 0 || index >= count )
        throw new IndexOutOfBoundsException( "Sort index outside axis: " + index );

    // track the current data-index held by each local position in the affected subset
    int[] currentOrder = oldOrder.clone();
    int[] swaps = new int[2 * ( oldOrder.length - 1 )];
    int used = 0;

    // reverse lookup: data-index -> local position currently holding that data-index
    int[] dataIndexToPosition = createInverseMapping( currentOrder );

    // fix each local position, already-correct positions naturally require no work
    for ( int pos = 0; pos < currentOrder.length; pos++ )
    {
      if ( currentOrder[pos] != newOrder[pos] )
      {
        // the data-index currently here, and the data-index that should be here.
        int current = currentOrder[pos];
        int wanted = newOrder[pos];

        // find the local position currently holding the wanted data-index.
        int targetPos = wanted < 0 || wanted >= dataIndexToPosition.length ? -1 : dataIndexToPosition[wanted];
        if ( targetPos <= pos )
          throw new IllegalArgumentException( "Sort order must be a permutation of the original indexes" );

        // convert local subset positions back to actual table positions.
        swaps[used++] = oldOrder[pos];
        swaps[used++] = oldOrder[targetPos];

        // mirror the swap in the local order model.
        currentOrder[pos] = wanted;
        currentOrder[targetPos] = current;

        // keep the reverse lookup consistent with currentOrder.
        dataIndexToPosition[wanted] = pos;
        dataIndexToPosition[current] = targetPos;
      }
    }
    return used == swaps.length ? swaps : Arrays.copyOf( swaps, used );
  }

  /************************************ createInverseMapping *************************************/
  /**
   * Builds a reverse lookup table from data-indices to array positions.
   * <p>
   * Given {@code order[i]} contains data-index values, constructs an inverse mapping
   * where {@code result[dataIndex]} gives the position of that data-index in the order
   * array. Enables O(1) lookup when searching for which position holds a specific data-index.
   *
   * @param order array of data-indices
   * @return inverse mapping where {@code result[order[i]] == i} for all valid {@code i}
   * @throws IllegalArgumentException if {@code order} contains duplicate data-indices
   */
  private int[] createInverseMapping( int[] order )
  {
    // find maximum data-index to determine array size needed
    int max = order[0];
    for ( int i = 1; i < order.length; i++ )
      if ( order[i] > max )
        max = order[i];

    // initialise all positions as unused
    int[] inverse = new int[max + 1];
    Arrays.fill( inverse, -1 );

    // map each data-index to its position, detecting duplicates
    for ( int i = 0; i < order.length; i++ )
    {
      if ( inverse[order[i]] != -1 )
        throw new IllegalArgumentException( "Duplicate value in order array: " + order[i] );
      inverse[order[i]] = i;
    }

    return inverse;
  }

}
