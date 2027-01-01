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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.IntFunction;
import java.util.function.IntPredicate;

/*************************************************************************************************/
/************************** Store filter conditions by header data index *************************/
/*************************************************************************************************/

public final class AxisFilters
{
  private HashMap<Integer, List<FilterCondition>> m_groups = new HashMap<>(); // ordered conditions per header

  // reads a candidate value from one source header
  @FunctionalInterface
  public interface CellValue
  {
    /******************************************** read ********************************************/
    Object read( int header, int candidate );
  }

  /****************************************** hasFilters *****************************************/
  public boolean hasFilters()
  {
    // check for any filtered header on this axis
    return !m_groups.isEmpty();
  }

  /****************************************** hasFilter ******************************************/
  public boolean hasFilter( int dataIndex )
  {
    // check whether the specified header has an active group
    return m_groups.containsKey( dataIndex );
  }

  /**************************************** hasOtherFilters **************************************/
  public boolean hasOtherFilters( int dataIndex )
  {
    // count distinct filtered headers, excluding the specified header
    return m_groups.size() > ( hasFilter( dataIndex ) ? 1 : 0 );
  }

  /******************************************** append *******************************************/
  public void append( int dataIndex, FilterCondition condition )
  {
    // keep each application in order, including repeated occurrences of the same condition
    Objects.checkIndex( dataIndex, Integer.MAX_VALUE );
    Objects.requireNonNull( condition );
    m_groups.computeIfAbsent( dataIndex, index -> new ArrayList<>() ).add( condition );
  }

  /****************************************** removeLast *****************************************/
  public FilterCondition removeLast( int dataIndex )
  {
    // remove just the latest occurrence and drop the key when the group is empty
    var group = m_groups.get( dataIndex );
    if ( group == null )
      return null;

    var condition = group.removeLast();
    if ( group.isEmpty() )
      m_groups.remove( dataIndex );
    return condition;
  }

  /******************************************** matches ******************************************/
  public boolean matches( IntFunction<?> valueAtHeader )
  {
    // test every group when no header is being cleared
    return matches( valueAtHeader, TableAxis.INVALID );
  }

  /******************************************** matches ******************************************/
  public boolean matches( IntFunction<?> valueAtHeader, int clearedHeader )
  {
    // evaluate the groups that would remain after clearing the specified header
    for ( var entry : m_groups.entrySet() )
    {
      if ( entry.getKey() == clearedHeader )
        continue;
      Object value = valueAtHeader.apply( entry.getKey() );
      for ( var condition : entry.getValue() )
        if ( !condition.matches( value ) )
          return false;
    }
    return true;
  }

  /**************************************** prepareScan ******************************************/
  IntPredicate prepareScan( int clearedHeader, CellValue values )
  {
    // prepare reusable evaluators once and keep the removed group out of this scan
    int size = m_groups.size() - ( hasFilter( clearedHeader ) ? 1 : 0 );
    int[] headers = new int[size];
    var groups = new FilterCondition[size][];
    int position = 0;
    for ( var entry : m_groups.entrySet() )
    {
      int header = entry.getKey();
      if ( header != clearedHeader )
      {
        headers[position] = header;
        var conditions = entry.getValue();
        var evaluators = new FilterCondition[conditions.size()];
        for ( int i = 0; i < evaluators.length; i++ )
          evaluators[i] = conditions.get( i ).forScan();
        groups[position++] = evaluators;
      }
    }

    // read each group's cell once without creating an iterator or reader per candidate
    return candidate ->
    {
      for ( int i = 0; i < headers.length; i++ )
      {
        Object value = values.read( headers[i], candidate );
        for ( var condition : groups[i] )
          if ( !condition.matches( value ) )
            return false;
      }
      return true;
    };
  }

  /******************************************** detach *******************************************/
  public Map<Integer, List<FilterCondition>> detach( int dataIndex )
  {
    // detach a whole header group as an immutable snapshot for replay
    var group = m_groups.remove( dataIndex );
    return group == null ? Map.of() : Map.of( dataIndex, List.copyOf( group ) );
  }

  /****************************************** detachAll ******************************************/
  public Map<Integer, List<FilterCondition>> detachAll()
  {
    // save every group independently of subsequent appends and restores
    var detached = new HashMap<Integer, List<FilterCondition>>();
    m_groups.forEach( ( index, group ) -> detached.put( index, List.copyOf( group ) ) );
    m_groups.clear();
    return Map.copyOf( detached );
  }

  /******************************************* restore *******************************************/
  public void restore( Map<Integer, List<FilterCondition>> detached )
  {
    // restore groups on a standalone store without an axis-specific bound
    restore( detached, Integer.MAX_VALUE );
  }

  /**************************************** validateRestore **************************************/
  void validateRestore( Map<Integer, List<FilterCondition>> detached, int count )
  {
    // reject invalid groups before any active criteria change
    for ( var entry : detached.entrySet() )
    {
      int index = Objects.checkIndex( entry.getKey(), count );
      var conditions = entry.getValue();
      if ( m_groups.containsKey( entry.getKey() ) || conditions.isEmpty() )
        throw new IllegalArgumentException( "Cannot restore filter group at header " + index );
      for ( var condition : conditions )
        Objects.requireNonNull( condition );
    }
  }

  /******************************************* restore *******************************************/
  void restore( Map<Integer, List<FilterCondition>> detached, int count )
  {
    // keep active lists independent of the saved snapshot
    validateRestore( detached, count );
    detached.forEach( ( index, group ) -> m_groups.put( index, new ArrayList<>( group ) ) );
  }

  /******************************************* discard *******************************************/
  void discard( Set<Integer> headers )
  {
    // walk the smaller set and avoid allocating snapshot map entries on a whole-axis redo
    if ( headers.size() < m_groups.size() )
    {
      for ( var header : headers )
        m_groups.remove( header );
    }
    else
      m_groups.keySet().removeIf( headers::contains );
  }

  /******************************************** insert *******************************************/
  public void insert( int start, int count )
  {
    // open a gap with no conditions and move each affected key exactly once
    Objects.checkFromIndexSize( start, count, Integer.MAX_VALUE );
    if ( count == 0 || m_groups.isEmpty() )
      return;

    var shifted = new HashMap<Integer, List<FilterCondition>>();
    m_groups.forEach( ( index, group ) ->
    {
      int target = index < start ? index : Math.addExact( index, count );
      shifted.put( Objects.checkIndex( target, Integer.MAX_VALUE ), group );
    } );
    m_groups = shifted;
  }

  /******************************************** delete *******************************************/
  public Map<Integer, List<FilterCondition>> delete( int start, int count )
  {
    // save removed groups under their original indexes and close the gap for survivors
    int end = Objects.checkFromIndexSize( start, count, Integer.MAX_VALUE ) + count;
    if ( count == 0 || m_groups.isEmpty() )
      return Map.of();

    var detached = new HashMap<Integer, List<FilterCondition>>();
    var shifted = new HashMap<Integer, List<FilterCondition>>();
    m_groups.forEach( ( index, group ) ->
    {
      if ( index < start )
        shifted.put( index, group );
      else if ( index < end )
        detached.put( index, List.copyOf( group ) );
      else
        shifted.put( index - count, group );
    } );
    m_groups = shifted;
    return Map.copyOf( detached );
  }

  /******************************************* truncate ******************************************/
  void truncate( int count )
  {
    // discard headers outside the current count after a direct model shrink
    if ( !m_groups.isEmpty() )
      m_groups.keySet().removeIf( index -> index >= count );
  }

  /********************************************* swap ********************************************/
  public void swap( int first, int second )
  {
    // move both groups with their headers even when one header has no conditions
    Objects.checkIndex( first, Integer.MAX_VALUE );
    Objects.checkIndex( second, Integer.MAX_VALUE );
    if ( first == second )
      return;

    var firstGroup = m_groups.remove( first );
    var secondGroup = m_groups.remove( second );
    if ( firstGroup != null )
      m_groups.put( second, firstGroup );
    if ( secondGroup != null )
      m_groups.put( first, secondGroup );
  }
}
