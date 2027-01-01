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

package rjc.table.view.axis;

import java.util.Arrays;
import java.util.BitSet;
import java.util.HashMap;
import java.util.Map;

import rjc.table.HashSetInt;

/*************************************************************************************************/
/***************** Compact storage for axis index nominal sizes and hidden state *****************/
/*************************************************************************************************/

/**
 * Compact storage for axis data-index nominal sizes and hidden state using signed short values.
 * <p>
 * This class provides memory-efficient storage for per-index sizing information in table axes.
 * Rather than storing size information for full axis, it uses array that grows dynamically as
 * needed to cover last non-defaulted sized entry.
 * Each entry is stored as a short (2 bytes) rather than an int (4 bytes) to minimise memory usage.
 * <p>
 * The storage scheme uses signed short values with special semantics:
 * <ul>
 * <li>{@link #DEFAULT} (Short.MAX_VALUE) - index uses default size</li>
 * <li>Positive value - index has explicit nominal size and is visible</li>
 * <li>Negative value - index is hidden (absolute value is the nominal size)</li>
 * </ul>
 * <p>
 * This encoding allows both size and visibility to be stored in a single value, reducing memory
 * overhead and simplifying operations that need to preserve hidden state whilst changing sizes.
 * 
 * @see AxisLayout
 */
public class IndexSize
{
  // constant indicating index should use default size
  public static final short DEFAULT          = Short.MAX_VALUE;

  // compact storage: positive = visible size, negative = hidden (abs is size), DEFAULT = use default
  private short[]           m_sizes;                           // signed nominal sizes
  private final BitSet      m_manuallyHidden = new BitSet();   // data indexes hidden by Hide

  /**************************************** constructor ******************************************/
  /**
   * Creates with no stored size or visibility information (every cell is default size and visible).
   */
  public IndexSize()
  {
    // initialise with no stored values
    reset();
  }

  /******************************************** reset ********************************************/
  /**
   * Clears all stored size and visibility information, resetting to empty state.
   */
  public void reset()
  {
    // reset to empty array
    m_sizes = new short[0];
    m_manuallyHidden.clear();
  }

  /*************************************** ensureCapacity ****************************************/
  /**
   * Expands internal array capacity to accommodate the specified index if needed.
   * 
   * @param requiredCapacity
   *                         minimum required index capacity
   */
  private void ensureCapacity( int requiredCapacity )
  {
    // expand array if index exceeds current capacity
    if ( requiredCapacity >= m_sizes.length )
    {
      // calculate new capacity with 25% growth factor
      int newCapacity = Math.max( requiredCapacity + 4, m_sizes.length + ( m_sizes.length >> 2 ) );
      short[] newSizes = new short[newCapacity];
      System.arraycopy( m_sizes, 0, newSizes, 0, m_sizes.length );
      // initialise new slots to DEFAULT (not zero)
      Arrays.fill( newSizes, m_sizes.length, newCapacity, DEFAULT );
      m_sizes = newSizes;
    }
  }

  /******************************************* setSize *******************************************/
  /**
   * Sets the nominal size for the specified index.
   * <p>
   * If {@code size} is {@link #DEFAULT} and {@code dataIndex} is beyond the stored array,
   * the call is a no-op — indices in that region are implicitly {@link #DEFAULT} and no
   * allocation is required.
   *
   * @param dataIndex
   *                  the cell index (data index, not view index)
   * @param size
   *                  the signed size, with ±{@link #DEFAULT} for default and negative for hidden
   */
  public void setSize( int dataIndex, short size )
  {
    // validate the signed size before storing it
    validateStoredSize( size );
    if ( size > 0 )
      m_manuallyHidden.clear( dataIndex );

    // no allocation needed — beyond array is implicitly DEFAULT
    if ( size == DEFAULT && dataIndex >= m_sizes.length )
      return;

    ensureCapacity( dataIndex );
    m_sizes[dataIndex] = size;
  }

  /************************************** validateStoredSize *************************************/
  static void validateStoredSize( short size )
  {
    // every stored size must change sign when visibility changes
    if ( size == 0 || size == Short.MIN_VALUE )
      throw new IllegalArgumentException( "Invalid stored size: " + size );
  }

  /******************************************* getSize *******************************************/
  /**
   * Gets the size (DEFAULT if default, negative if hidden) for the specified index.
   * 
   * @param dataIndex
   *                  the cell index (data index, not view index)
   * @return the size value (DEFAULT if default, negative if hidden)
   */
  public short getSize( int dataIndex )
  {
    // return default if index beyond stored range
    if ( dataIndex >= m_sizes.length )
      return DEFAULT;

    // return stored value (negative indicates hidden)
    return m_sizes[dataIndex];
  }

  /****************************************** resetSize ******************************************/
  /**
   * Resets the size for specified index to default size, preserving hidden state.
   * 
   * @param dataIndex
   *                  the cell index to clear
   * @return true if the size was changed, false if already default or out of bounds
   */
  public boolean resetSize( int dataIndex )
  {
    // no change needed if beyond array or already default
    if ( dataIndex >= m_sizes.length || m_sizes[dataIndex] == DEFAULT || m_sizes[dataIndex] == -DEFAULT )
      return false;

    // revert to default whilst preserving hidden state
    if ( m_sizes[dataIndex] < 0 )
      m_sizes[dataIndex] = (short) -DEFAULT;
    else
      m_sizes[dataIndex] = DEFAULT;

    return true;
  }

  /*************************************** resetSizeOfAll ****************************************/
  /**
   * Resets sizes of all indices to default size preserving hidden state.
   */
  public void resetSizeOfAll()
  {
    // reset all to DEFAULT whilst preserving hidden state
    for ( int i = 0; i < m_sizes.length; i++ )
      if ( m_sizes[i] < 0 )
        m_sizes[i] = (short) -DEFAULT;
      else
        m_sizes[i] = DEFAULT;
  }

  /************************************** applyMinimumSize ***************************************/
  /**
   * Enforces a minimum size on all stored sizes, preserving hidden state.
   * 
   * @param minSize
   *                the minimum size to enforce
   */
  public void applyMinimumSize( short minSize )
  {
    // keep the minimum within the custom size range
    if ( minSize < 1 || minSize >= DEFAULT )
      throw new IllegalArgumentException( "Invalid minimum size: " + minSize );

    // scan all stored sizes and enforce minimum
    for ( int i = 0; i < m_sizes.length; i++ )
    {
      short size = m_sizes[i];
      short absSize = size < 0 ? (short) -size : size;
      // only adjust non-default sizes below minimum
      if ( absSize != DEFAULT && absSize < minSize )
      {
        // preserve hidden state whilst enforcing minimum
        if ( size < 0 )
          m_sizes[i] = (short) -minSize;
        else
          m_sizes[i] = minSize;
      }
    }
  }

  /******************************************* hide **********************************************/
  /**
   * Hides the specified index by negating its size value if not already hidden.
   * 
   * @param dataIndex
   *                  the cell index to hide
   * @return true if hidden state was changed, false if already hidden
   */
  public boolean hide( int dataIndex )
  {
    // expand array capacity if needed
    ensureCapacity( dataIndex );

    // no change if already hidden (negative)
    if ( m_sizes[dataIndex] < 0 )
      return false;

    // negate to mark as hidden
    m_sizes[dataIndex] = (short) -m_sizes[dataIndex];
    m_manuallyHidden.set( dataIndex );
    return true;
  }

  /****************************************** unhide *********************************************/
  /**
   * Unhides the specified index by making its size value positive.
   * 
   * @param dataIndex
   *                  the cell index to unhide
   * @return true if hidden state was changed, false if already visible or out of bounds
   */
  public boolean unhide( int dataIndex )
  {
    // no change if beyond array or already visible (non-negative)
    if ( dataIndex >= m_sizes.length || m_sizes[dataIndex] >= 0 )
      return false;

    // negate to mark as visible
    m_sizes[dataIndex] = (short) -m_sizes[dataIndex];
    m_manuallyHidden.clear( dataIndex );
    return true;
  }

  /***************************************** unhideAll *******************************************/
  /**
   * Unhides all currently hidden indices.
   * 
   * @return set of indexes that were unhidden (null if none were hidden)
   */
  public HashSetInt unhideAll()
  {
    // find and unhide all negative (hidden) values
    var unhidden = new HashSetInt();
    for ( int i = 0; i < m_sizes.length; i++ )
      if ( m_sizes[i] < 0 )
      {
        m_sizes[i] = (short) -m_sizes[i];
        unhidden.add( i );
      }

    m_manuallyHidden.clear();
    return unhidden.isEmpty() ? null : unhidden;
  }

  /*************************************** isManuallyHidden **************************************/
  boolean isManuallyHidden( int index )
  {
    // distinguish manual hiding from sign-only hiding
    return m_manuallyHidden.get( index );
  }

  /************************************ validateVisibilityChanges ********************************/
  void validateVisibilityChanges( BitSet changes )
  {
    // sign-only replay must leave manually hidden items alone
    if ( changes.intersects( m_manuallyHidden ) )
      throw new IllegalArgumentException( "Visibility change overlaps manually hidden indexes" );
  }

  /**************************************** toggleVisibility *************************************/
  void toggleVisibility( BitSet changes )
  {
    // reserve storage once and negate the already validated sizes
    ensureCapacity( changes.length() - 1 );
    for ( int index = changes.nextSetBit( 0 ); index >= 0; index = changes.nextSetBit( index + 1 ) )
      m_sizes[index] = (short) -m_sizes[index];
  }

  /******************************************* swapSizes *****************************************/
  boolean swapSizes( int first, int second )
  {
    // move the hiding reason even when signed sizes are equal
    short firstSize = getSize( first );
    short secondSize = getSize( second );
    boolean firstManual = isManuallyHidden( first );
    boolean secondManual = isManuallyHidden( second );
    if ( firstSize == secondSize && firstManual == secondManual )
      return false;

    setSize( first, secondSize );
    setSize( second, firstSize );
    m_manuallyHidden.set( first, secondManual );
    m_manuallyHidden.set( second, firstManual );
    return firstSize != secondSize;
  }

  /***************************************** getManualFlags **************************************/
  BitSet getManualFlags( int start, int count )
  {
    // copy a relative snapshot for structural undo
    return m_manuallyHidden.get( start, start + count );
  }

  /*************************************** restoreManualFlags ************************************/
  void restoreManualFlags( int start, BitSet flags )
  {
    // restore flags for signed sizes inserted from the same snapshot
    for ( int bit = flags.nextSetBit( 0 ); bit >= 0; bit = flags.nextSetBit( bit + 1 ) )
      m_manuallyHidden.set( start + bit );
  }

  /***************************************** shiftManualUp ***************************************/
  private void shiftManualUp( int start, int count )
  {
    // move high to low to avoid overwriting flags that still need to move
    if ( count == 0 )
      return;
    for ( int bit = m_manuallyHidden.length() - 1; bit >= start; bit = m_manuallyHidden.previousSetBit( bit - 1 ) )
    {
      m_manuallyHidden.clear( bit );
      m_manuallyHidden.set( bit + count );
    }
  }

  /************************************** getHiddenIndexes ***************************************/
  /**
   * Returns a set containing all currently hidden cell indices.
   * 
   * @return set of hidden cell data-indices (empty if none hidden)
   */
  public HashSetInt getHiddenIndexes()
  {
    // collect all indices with negative (hidden) values
    var hidden = new HashSetInt();
    for ( int i = 0; i < m_sizes.length; i++ )
      if ( m_sizes[i] < 0 )
        hidden.add( i );

    return hidden;
  }

  /************************************ getNonDefaultIndexes *************************************/
  /**
   * Returns a map of all cell indexes with non-default size or hidden.
   * 
   * @return map of data-index to size (negative if hidden)
   */
  public Map<Integer, Short> getNonDefaultIndexes()
  {
    // collect all indices with non-default sizes
    var nonDefaults = new HashMap<Integer, Short>();
    for ( int i = 0; i < m_sizes.length; i++ )
    {
      short size = m_sizes[i];
      if ( size != DEFAULT )
        nonDefaults.put( i, size );
    }
    return nonDefaults;
  }

  /****************************************** truncate *******************************************/
  /**
   * Truncates the internal array to the specified size, discarding data beyond the new size.
   * 
   * @param newSize
   *                the new maximum index + 1
   */
  public void truncate( int newSize )
  {
    // only truncate if new size is smaller
    if ( newSize < m_sizes.length )
    {
      short[] newSizes = new short[newSize];
      System.arraycopy( m_sizes, 0, newSizes, 0, newSize );
      m_sizes = newSizes;
      m_manuallyHidden.clear( newSize, Math.max( newSize, m_manuallyHidden.length() ) );
    }
  }

  /**************************************** reorderIndexes ***************************************/
  /**
   * Reorders the size and hidden data when indices are moved in the data-model.
   * <p>
   * Handles the complex case where multiple indices are moved together to a new position,
   * requiring all other indices to shift accordingly.
   *
   * @param sortedIndexes
   *                      sorted array of source data-indices being moved
   * @param insertIndex
   *                      target position for insertion in data space
   */
  public void reorderIndexes( int[] sortedIndexes, int insertIndex )
  {
    // calculate actual insert position accounting for removed elements
    int insertPosition = insertIndex;
    for ( int sourceIndex : sortedIndexes )
    {
      if ( sourceIndex < insertIndex )
        insertPosition--;
      else
        break;
    }

    // determine required array size after reordering
    int maxIndex = Math.max( m_sizes.length - 1, insertPosition + sortedIndexes.length - 1 );
    int lastUnmoved = m_sizes.length - 1;
    while ( lastUnmoved >= 0 && Arrays.binarySearch( sortedIndexes, lastUnmoved ) >= 0 )
      lastUnmoved--;
    if ( lastUnmoved >= 0 )
      maxIndex = Math.max( maxIndex, adjustedIndex( lastUnmoved, insertPosition, sortedIndexes ) );
    if ( maxIndex < 0 )
      return;

    // create new array with default values
    short[] newSizes = new short[maxIndex + 1];
    var newManual = new BitSet();
    Arrays.fill( newSizes, DEFAULT );

    // copy moved indices to their new positions
    for ( int i = 0; i < sortedIndexes.length; i++ )
    {
      int sourceIndex = sortedIndexes[i];
      if ( sourceIndex < m_sizes.length )
      {
        newSizes[insertPosition + i] = m_sizes[sourceIndex];
        if ( m_manuallyHidden.get( sourceIndex ) )
          newManual.set( insertPosition + i );
      }
    }

    // copy non-moved indices to adjusted positions
    for ( int sourceIndex = 0; sourceIndex < m_sizes.length; sourceIndex++ )
    {
      // skip moved indices
      if ( Arrays.binarySearch( sortedIndexes, sourceIndex ) >= 0 )
        continue;

      // calculate where this index moves to after reordering
      int targetIndex = adjustedIndex( sourceIndex, insertPosition, sortedIndexes );
      if ( targetIndex <= maxIndex )
      {
        newSizes[targetIndex] = m_sizes[sourceIndex];
        if ( m_manuallyHidden.get( sourceIndex ) )
          newManual.set( targetIndex );
      }
    }

    m_sizes = newSizes;
    m_manuallyHidden.clear();
    m_manuallyHidden.or( newManual );
  }

  /**************************************** adjustedIndex ****************************************/
  /**
   * Calculates the new index position for a non-moved index after reordering.
   * 
   * @param originalIndex
   *                      the original index position
   * @param insertIndex
   *                      where moved indices were inserted
   * @param movedSorted
   *                      sorted array of indices that were moved
   * @return adjusted index position after reordering
   */
  private int adjustedIndex( int originalIndex, int insertIndex, int[] movedSorted )
  {
    // count how many moved indices were before this index
    int before = 0;
    while ( before < movedSorted.length && movedSorted[before] < originalIndex )
      before++;

    // adjust position based on insertion point
    if ( originalIndex < insertIndex + before )
      return originalIndex - before;

    return originalIndex - before + movedSorted.length;
  }

  /***************************************** deleteSizes *****************************************/
  /**
   * Removes {@code count} entries from {@code start}, shifts the tail down, and returns the
   * captured sizes. Entries beyond the stored array are treated as {@link #DEFAULT}.
   *
   * @param start first data index of the range to remove
   * @param count number of consecutive entries to remove
   * @return array of {@code count} captured sizes (may contain {@link #DEFAULT})
   */
  public short[] deleteSizes( int start, int count )
  {
    // capture sizes before removal (getSize handles out-of-bounds → DEFAULT)
    short[] captured = new short[count];
    for ( int i = 0; i < count; i++ )
      captured[i] = getSize( start + i );

    // nothing stored at or beyond start — nothing to shift
    if ( start >= m_sizes.length )
      return captured;

    int copyFrom = start + count;
    // clear deleted flags and move the surviving flags low to high
    if ( count > 0 )
    {
      m_manuallyHidden.clear( start, copyFrom );
      for ( int bit = m_manuallyHidden.nextSetBit( copyFrom ); bit >= 0; bit = m_manuallyHidden.nextSetBit( bit + 1 ) )
      {
        m_manuallyHidden.clear( bit );
        m_manuallyHidden.set( bit - count );
      }
    }
    if ( copyFrom < m_sizes.length )
    {
      // shift tail down and truncate
      System.arraycopy( m_sizes, copyFrom, m_sizes, start, m_sizes.length - copyFrom );
      m_sizes = Arrays.copyOf( m_sizes, m_sizes.length - count );
    }
    else
      // deleted range extends to or beyond end — just truncate to start
      m_sizes = Arrays.copyOf( m_sizes, start );

    return captured;
  }

  /***************************************** insertSizes *****************************************/
  /**
   * Inserts {@code sizes} at {@code start}, shifting all existing entries from that position
   * upward by {@code sizes.length}. Gaps between the old array end and {@code start} are
   * filled with {@link #DEFAULT}.
   *
   * @param start data index at which to insert
   * @param sizes sizes to insert (in order, may contain {@link #DEFAULT})
   */
  public void insertSizes( int start, short[] sizes )
  {
    // validate the whole run before writing or shifting any stored sizes
    for ( short size : sizes )
      validateStoredSize( size );

    int count = sizes.length;
    int oldLen = m_sizes.length;

    if ( start >= oldLen )
    {
      // no existing entries to shift — just write non-default sizes
      for ( int i = 0; i < count; i++ )
        if ( sizes[i] != DEFAULT )
          setSize( start + i, sizes[i] );
      return;
    }

    // build new array: prefix | inserted sizes | shifted suffix
    int newLen = oldLen + count;
    short[] newSizes = new short[newLen];
    Arrays.fill( newSizes, DEFAULT );
    System.arraycopy( m_sizes, 0, newSizes, 0, start ); // prefix
    System.arraycopy( sizes, 0, newSizes, start, count ); // inserted
    System.arraycopy( m_sizes, start, newSizes, start + count, oldLen - start ); // suffix
    m_sizes = newSizes;
    shiftManualUp( start, count );
  }

  /**
   * Inserts {@code count} default-sized entries at {@code start}, shifting all existing entries
   * from that position upward by {@code count}. If {@code start} is beyond the stored array,
   * the new slots are implicitly {@link #DEFAULT} and no allocation is required.
   *
   * @param start data index at which to insert
   * @param count number of consecutive default-sized entries to insert
   */
  public void insertSizes( int start, int count )
  {
    // nothing to shift if insertion point is beyond stored range — new slots are implicitly DEFAULT
    if ( start >= m_sizes.length )
      return;

    // build new array: prefix | DEFAULT slots | shifted suffix
    int oldLen = m_sizes.length;
    short[] newSizes = new short[oldLen + count];
    Arrays.fill( newSizes, DEFAULT );
    System.arraycopy( m_sizes, 0, newSizes, 0, start ); // prefix
    System.arraycopy( m_sizes, start, newSizes, start + count, oldLen - start ); // shifted suffix
    m_sizes = newSizes;
    shiftManualUp( start, count );
  }

  /************************************* calculateTotalPixels ************************************/
  /**
   * Calculates the total pixels for all body cells based on nominal size, default size, hidden
   * state and zoom factor.
   * 
   * @param count
   *                    total number of indices in the axis
   * @param defaultSize
   *                    default size for indices without explicit size
   * @param zoom
   *                    zoom factor for pixel scaling
   * @return total pixels for all visible body cells
   */
  public int calculateTotalPixels( int count, int defaultSize, double zoom )
  {
    // start assuming all indices use default size
    int defaultSizeCount = count;
    int customSizePixels = 0;

    // scan stored sizes and adjust total for hidden and non-default sizes
    for ( int i = 0; i < m_sizes.length && i < count; i++ )
    {
      short size = m_sizes[i];

      if ( size == DEFAULT )
        continue; // uses default, already counted

      // hidden cells take no space and visible custom cells are scaled individually
      defaultSizeCount--;
      if ( size > 0 )
        customSizePixels += scaleVisibleSize( size, zoom );
    }

    return customSizePixels + defaultSizeCount * scaleVisibleSize( defaultSize, zoom );
  }

  /******************************************* toPixels ******************************************/
  static int toPixels( short size, int defaultSize, double zoom )
  {
    // skip hidden cells and resolve the default marker before scaling
    if ( size < 0 )
      return 0;
    return scaleVisibleSize( size == DEFAULT ? defaultSize : size, zoom );
  }

  /*************************************** scaleVisibleSize **************************************/
  private static int scaleVisibleSize( int size, double zoom )
  {
    // keep every visible body cell at least one pixel wide or high
    return Math.max( 1, (int) ( size * zoom ) );
  }

}
