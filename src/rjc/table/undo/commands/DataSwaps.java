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
import rjc.table.data.IDataSwapColumns;
import rjc.table.data.IDataSwapRows;
import rjc.table.data.TableData;
import rjc.table.view.TableView;
import rjc.table.view.axis.TableAxis;

/*************************************************************************************************/
/**************************** Replay data swaps across registered axes ****************************/
/*************************************************************************************************/

final class DataSwaps
{
  // swaps two data slots and reports whether the model accepted the change
  @FunctionalInterface
  private interface Swapper
  {
    /******************************************* swap ********************************************/
    boolean swap( int first, int second );
  }

  /**************************************** constructor ******************************************/
  private DataSwaps()
  {
    // provide only the shared swap operation
  }

  /******************************************* apply *********************************************/
  static void apply( TableData data, Orientation orientation, int[] swaps, boolean inverse )
  {
    // take one participant snapshot and apply the same sequence to the model and each axis
    var axes = TableView.getAxesForData( data, orientation );
    Swapper swapper = orientation == Orientation.HORIZONTAL ? ( (IDataSwapColumns) data )::swapColumns
        : ( (IDataSwapRows) data )::swapRows;

    for ( int i = 0; i < swaps.length; i += 2 )
    {
      int pair = inverse ? swaps.length - i - 2 : i;
      if ( !swap( swapper, axes, swaps[pair], swaps[pair + 1] ) )
      {
        // a rejected model swap leaves that pair unchanged, so reverse the preceding swaps only
        for ( int j = i - 2; j >= 0; j -= 2 )
        {
          int previous = inverse ? swaps.length - j - 2 : j;
          if ( !swap( swapper, axes, swaps[previous], swaps[previous + 1] ) )
            throw new IllegalStateException( "Could not roll back table data swaps" );
        }
        throw new IllegalStateException( "Could not swap table data" );
      }
    }
  }

  /******************************************** swap *********************************************/
  private static boolean swap( Swapper data, List<TableAxis> axes, int first, int second )
  {
    // update view state only after the corresponding model swap succeeds
    if ( !data.swap( first, second ) )
      return false;
    for ( TableAxis axis : axes )
      axis.swapSizes( first, second );
    return true;
  }
}
