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

import java.util.List;

import javafx.geometry.Orientation;
import rjc.table.HashSetInt;
import rjc.table.data.IDataSwapColumns;
import rjc.table.data.IDataSwapRows;
import rjc.table.data.TableData;
import rjc.table.undo.IUndoCommand;
import rjc.table.view.axis.TableAxis;

/*************************************************************************************************/
/******************* UndoCommand for reordering columns or rows in table-data ********************/
/*************************************************************************************************/

/**
 * Undoable command for reordering columns or rows using minimal swaps at data-level,
 * keeping all associated {@link TableAxis} index sizes synchronised.
 * <p>
 * Moves selected items to a target position via cycle decomposition, operating
 * only on the affected range. Uses the mathematically optimal number of swaps.
 * The same permutation is applied to the data and to each axis's nominal sizes,
 * ensuring column/row widths and heights follow the reorder.
 * <p>
 * Example: moving [0,1] to position 3 in [0,1,2,3,4] (i.e. between 2 &amp; 3)
 * produces [2,0,1,3,4].
 *
 * @see IUndoCommand
 * @see TableData
 * @see TableAxis
 * @see IDataSwapColumns
 * @see IDataSwapRows
 */
public class CommandReorderData implements IUndoCommand
{
  @FunctionalInterface
  private interface Swapper // functional interface for swapping two indexed elements
  {
    void swap( int i, int j );
  }

  private TableData         m_data;            // table data to reorder (null if no-op)
  private final Orientation m_orientation;     // HORIZONTAL for columns, VERTICAL for rows
  private final int         m_minIndex;        // cached minimum data-index in affected range
  private final int         m_maxIndex;        // cached maximum data-index in affected range
  private final int[]       m_selectedIndexes; // sorted array of data-indices being moved
  private final int         m_insertIndex;     // data-index where selected items are inserted
  private final Swapper     m_dataSwapper;     // swaps columns or rows in underlying data
  private final Swapper     m_sizeSwapper;     // swaps index sizes across all axes
  private String            m_text;            // cached command description for undo/redo UI

  /**************************************** constructor ******************************************/
  /**
   * Creates and immediately executes the reordering operation. If no items
   * actually move, {@link #isValid()} returns {@code false} and this command
   * should not be pushed onto the undo stack.
   *
   * @param data        the table data to reorder; must implement {@link IDataSwapColumns}
   *                    for {@code HORIZONTAL} orientation or {@link IDataSwapRows} for
   *                    {@code VERTICAL} orientation
   * @param orientation {@code HORIZONTAL} for columns, {@code VERTICAL} for rows
   * @param selected    set of data-indices to move; must be non-empty
   * @param insertIndex pre-move data boundary at which the selected items are inserted
   * @param axes        all {@link TableAxis} instances whose nominal sizes must be kept
   *                    in sync with the reorder; may be empty but must not be {@code null}
   * @throws ClassCastException if {@code data} does not implement the required swap interface
   */
  public CommandReorderData( TableData data, Orientation orientation, HashSetInt selected, int insertIndex,
      List<TableAxis> axes )
  {
    // prepare reorder command
    m_data = data;
    m_orientation = orientation;
    m_selectedIndexes = selected.toSortedArray();
    m_insertIndex = insertIndex;

    // assign data-swapper method reference based on orientation
    if ( m_orientation == Orientation.HORIZONTAL )
      m_dataSwapper = ( (IDataSwapColumns) m_data )::swapColumns;
    else
      m_dataSwapper = ( (IDataSwapRows) m_data )::swapRows;

    // size-swapper applies the same swap to every axis in one call
    m_sizeSwapper = ( i, j ) -> axes.forEach( axis -> axis.swapSizes( i, j ) );

    // the insertion boundary itself is outside the affected range unless a source reaches it
    int selMin = m_selectedIndexes[0];
    int selMax = m_selectedIndexes[m_selectedIndexes.length - 1];
    m_minIndex = Math.min( selMin, insertIndex );
    m_maxIndex = Math.max( selMax, insertIndex - 1 );

    // apply permutation; sizes only need reordering when data actually moved
    var perm = buildPermutation( m_minIndex, m_maxIndex, m_selectedIndexes, m_insertIndex );
    if ( applyPermutation( perm, m_minIndex, m_dataSwapper ) > 0 )
    {
      applyPermutation( perm, m_minIndex, m_sizeSwapper );
      m_data.signalTableChanged();
    }
    else
      m_data = null;
  }

  /********************************************* redo ********************************************/
  /**
   * Re-executes the reordering operation after an undo.
   */
  @Override
  public void redo()
  {
    // apply forward permutation to data and sizes, then signal change
    var perm = buildPermutation( m_minIndex, m_maxIndex, m_selectedIndexes, m_insertIndex );
    applyPermutation( perm, m_minIndex, m_dataSwapper );
    applyPermutation( perm, m_minIndex, m_sizeSwapper );
    m_data.signalTableChanged();
  }

  /********************************************* undo ********************************************/
  /**
   * Reverses the reordering operation.
   */
  @Override
  public void undo()
  {
    // apply inverse permutation to data and sizes, then signal change
    var perm = buildPermutation( m_minIndex, m_maxIndex, m_selectedIndexes, m_insertIndex );
    var inverse = invertPermutation( perm, m_minIndex );
    applyPermutation( inverse, m_minIndex, m_dataSwapper );
    applyPermutation( inverse, m_minIndex, m_sizeSwapper );
    m_data.signalTableChanged();
  }

  /********************************************* text ********************************************/
  /**
   * Returns a description of this command for undo/redo UI.
   *
   * @return command description
   */
  @Override
  public String text()
  {
    // lazily build and cache command description
    if ( m_text == null )
    {
      String type = m_orientation == Orientation.HORIZONTAL ? "column" : "row";
      String plural = m_selectedIndexes.length == 1 ? "" : "s";
      m_text = "Moved " + m_selectedIndexes.length + " " + type + plural;
    }
    return m_text;
  }

  /******************************************* isValid *******************************************/
  /**
   * Checks if this command is valid.
   *
   * @return {@code true} if items were actually moved
   */
  @Override
  public boolean isValid()
  {
    // command is valid if data moves were needed
    return m_data != null;
  }

  /**************************************** buildMoveOrder ***************************************/
  public static int[] buildMoveOrder( int count, int[] sortedSourceIndexes, int insertionIndex )
  {
    // check the pre-move boundary and the strictly increasing source data indexes
    if ( count < 0 || sortedSourceIndexes == null || insertionIndex < 0 || insertionIndex > count )
      throw new IllegalArgumentException( "Invalid move count, sources or insertion index" );

    int previous = -1;
    for ( int index : sortedSourceIndexes )
    {
      if ( index <= previous || index >= count )
        throw new IllegalArgumentException( "Invalid or unsorted source index: " + index );
      previous = index;
    }

    return buildPermutation( 0, count - 1, sortedSourceIndexes, insertionIndex );
  }

  /**************************************** applySizeOrder ***************************************/
  public static void applySizeOrder( TableAxis axis, int[] order, boolean inverse )
  {
    // validate the entire permutation before moving any nominal sizes
    if ( axis == null || order == null || order.length != axis.getCount() )
      throw new IllegalArgumentException( "Size order must match the axis count" );

    boolean[] seen = new boolean[order.length];
    for ( int index : order )
    {
      if ( index < 0 || index >= order.length || seen[index] )
        throw new IllegalArgumentException( "Invalid or duplicate order index: " + index );
      seen[index] = true;
    }

    applyPermutation( inverse ? invertPermutation( order, 0 ) : order, 0, axis::swapSizes );
  }

  /************************************** buildPermutation ***************************************/
  /**
   * Computes the target permutation of data-indices within the affected range
   * [{@code minIndex}…{@code maxIndex}] after the selected items are moved
   * to the insertion point.
   *
   * @return array of length {@code (maxIndex - minIndex + 1)} where
   *         {@code result[i]} is the data-index that should occupy position
   *         {@code (minIndex + i)} after reordering
   */
  private static int[] buildPermutation( int minIndex, int maxIndex, int[] sources, int insertionIndex )
  {
    // build the stable order within the requested range
    int size = maxIndex - minIndex + 1;
    int[] result = new int[size];

    // mark which positions in the affected range are currently selected
    boolean[] isSelected = new boolean[size];
    for ( int idx : sources )
      isSelected[idx - minIndex] = true;

    // step 1: non-selected items before the insertion point (original order)
    int pos = 0;
    for ( int i = minIndex; i < insertionIndex && i <= maxIndex; i++ )
      if ( !isSelected[i - minIndex] )
        result[pos++] = i;

    // step 2: all selected items (preserving relative order)
    for ( int sel : sources )
      result[pos++] = sel;

    // step 3: non-selected items at or after the insertion point
    for ( int i = insertionIndex; i <= maxIndex; i++ )
      if ( !isSelected[i - minIndex] )
        result[pos++] = i;

    return result;
  }

  /************************************* invertPermutation ***************************************/
  /**
   * Inverts a permutation such that applying the inverse restores the original order.
   * Indices are absolute (offset by {@code offset}).
   *
   * @param permutation the permutation to invert
   * @param offset      the first data-index in the range
   * @return the inverse permutation, using the same absolute index convention
   */
  private static int[] invertPermutation( int[] permutation, int offset )
  {
    // reverse the source and destination indexes within the same range
    int[] inverse = new int[permutation.length];
    for ( int i = 0; i < permutation.length; i++ )
      inverse[permutation[i] - offset] = i + offset;
    return inverse;
  }

  /************************************** applyPermutation ***************************************/
  /**
   * Applies a permutation using cycle decomposition, performing the minimum number
   * of swaps via the supplied {@link Swapper}. Indices are absolute (offset by
   * {@code offset}).
   *
   * @param permutation target arrangement
   * @param offset      the first data-index in the range
   * @param swapper     the swap operation to apply (data or sizes)
   * @return number of swaps performed
   */
  private static int applyPermutation( int[] permutation, int offset, Swapper swapper )
  {
    // visit each permutation cycle once
    boolean[] visited = new boolean[permutation.length];
    int swapCount = 0;
    for ( int start = 0; start < permutation.length; start++ )
    {
      if ( visited[start] )
        continue;

      // fill each destination from its original source, carrying the first item to the last destination
      int current = start;
      int next = permutation[current] - offset;
      while ( next != start )
      {
        swapper.swap( current + offset, next + offset );
        swapCount++;
        visited[current] = true;
        current = next;
        next = permutation[current] - offset;
      }
      visited[current] = true;
    }

    return swapCount;
  }

}