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

import java.util.Locale;
import java.util.regex.Pattern;

/*************************************************************************************************/
/******************************* Test a cell value against a filter ******************************/
/*************************************************************************************************/

@FunctionalInterface
public interface FilterCondition
{
  /******************************************* matches *******************************************/
  boolean matches( Object value );

  /******************************************* forScan *******************************************/
  default FilterCondition forScan()
  {
    // stateless conditions can be reused directly during a scan
    return this;
  }

  /******************************************* contains ******************************************/
  static FilterCondition contains( String text, boolean caseSensitive )
  {
    // normalise the search term once and treat null cell values as empty text
    if ( caseSensitive )
      return value -> asText( value ).contains( text );

    String searchText = text.toLowerCase( Locale.ROOT );
    return value -> asText( value ).toLowerCase( Locale.ROOT ).contains( searchText );
  }

  /****************************************** startsWith ******************************************/
  static FilterCondition startsWith( String text, boolean caseSensitive )
  {
    // normalise the prefix once and treat null cell values as empty text
    if ( caseSensitive )
      return value -> asText( value ).startsWith( text );

    String searchText = text.toLowerCase( Locale.ROOT );
    return value -> asText( value ).toLowerCase( Locale.ROOT ).startsWith( searchText );
  }

  /******************************************** regex ********************************************/
  static FilterCondition regex( String text, boolean caseSensitive )
  {
    // compile once and look for a match anywhere in each cell's text
    Pattern pattern = Pattern.compile( text, caseSensitive ? 0 : Pattern.CASE_INSENSITIVE );
    return new FilterCondition()
    {
      @Override
      public boolean matches( Object value )
      {
        // keep individual tests independent of any scan in progress
        return pattern.matcher( asText( value ) ).find();
      }

      @Override
      public FilterCondition forScan()
      {
        // keep mutable matcher state local to this scan and out of history
        var matcher = pattern.matcher( "" );
        return value -> matcher.reset( asText( value ) ).find();
      }
    };
  }

  /******************************************* asText ********************************************/
  private static String asText( Object value )
  {
    // use the same representation as the table's existing text filters
    return value == null ? "" : value.toString();
  }
}
