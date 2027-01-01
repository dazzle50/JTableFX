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

import java.lang.ref.WeakReference;

import javafx.geometry.Orientation;
import rjc.table.undo.IUndoCommand;
import rjc.table.view.TableView;
import rjc.table.view.axis.TableAxis;

/*************************************************************************************************/
/************************* Undo command for changes local to one table view **********************/
/*************************************************************************************************/

public abstract class AbstractViewCommand implements IUndoCommand
{
  private final WeakReference<TableView> m_view;        // view affected by this command
  private final String                   m_viewId;      // view label captured when the command was created
  private final Orientation              m_orientation; // affected axis, or null for a whole-view command

  /**************************************** constructor ******************************************/
  protected AbstractViewCommand( TableView view )
  {
    // prepare a command with no single affected axis
    this( view, null );
  }

  /**************************************** constructor ******************************************/
  protected AbstractViewCommand( TableView view, TableAxis axis )
  {
    // retain the label and axis orientation without retaining the view or its axes
    m_view = new WeakReference<>( view );
    m_viewId = view.getId();
    if ( axis == null )
      m_orientation = null;
    else if ( axis == view.getColumnsAxis() )
      m_orientation = Orientation.HORIZONTAL;
    else if ( axis == view.getRowsAxis() )
      m_orientation = Orientation.VERTICAL;
    else
      throw new IllegalArgumentException( "Axis does not belong to the view" );
  }

  /**************************************** getLiveView ******************************************/
  protected final TableView getLiveView()
  {
    // resolve the weak reference once and ignore views that have been retired
    TableView view = m_view.get();
    return view == null || view.isDisposed() ? null : view;
  }

  /***************************************** getViewId *******************************************/
  protected final String getViewId()
  {
    // use the saved label so descriptions work after the view is gone
    return m_viewId;
  }

  /**************************************** isColumnAxis ******************************************/
  protected final boolean isColumnAxis()
  {
    // identify the affected axis for replay and descriptions
    return m_orientation == Orientation.HORIZONTAL;
  }

  /******************************************* getAxis *******************************************/
  protected final TableAxis getAxis( TableView view )
  {
    // get the affected axis from the live view used for this replay
    return isColumnAxis() ? view.getColumnsAxis() : view.getRowsAxis();
  }

  /************************************* withViewLabel *******************************************/
  protected final String withViewLabel( String description )
  {
    // prefix the description with the view's saved ID when it has one
    return m_viewId == null ? description : m_viewId + " - " + description;
  }

  /***************************************** isObsolete ******************************************/
  @Override
  public final boolean isObsolete()
  {
    // only commands that can still reach a live view need a history entry
    return getLiveView() == null;
  }

  /******************************************** redo *********************************************/
  @Override
  public final void redo()
  {
    // hold a strong reference only for the duration of replay
    TableView view = getLiveView();
    if ( view != null )
      redo( view );
  }

  /******************************************** undo *********************************************/
  @Override
  public final void undo()
  {
    // hold a strong reference only for the duration of replay
    TableView view = getLiveView();
    if ( view != null )
      undo( view );
  }

  /******************************************** redo *********************************************/
  protected abstract void redo( TableView view );

  /******************************************** undo *********************************************/
  protected abstract void undo( TableView view );
}
