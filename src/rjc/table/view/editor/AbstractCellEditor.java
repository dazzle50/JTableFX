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

package rjc.table.view.editor;

import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.event.EventHandler;
import javafx.scene.Node;
import javafx.scene.control.Control;
import javafx.scene.control.TextInputControl;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.ScrollEvent;
import rjc.table.control.ExpandingField;
import rjc.table.control.IObservableStatus;
import rjc.table.data.TableData;
import rjc.table.signal.ObservableStatus.Level;
import rjc.table.undo.commands.CommandSetValue;
import rjc.table.view.TableView;
import rjc.table.view.cell.CellDrawer;

/*************************************************************************************************/
/************************** Abstract base class for a table cell editor **************************/
/*************************************************************************************************/

/**
 * Base class for JavaFX controls used as table cell editors.
 * <p>
 * Handles editor placement, focus/keyboard lifecycle, validation status, and the default undoable
 * commit to the table data model. Subclasses provide the control and convert between the control's
 * content and the cell value.
 * <p>
 * Only one editor can be active across all table views, including multiple instances of the same
 * editor class. Subclasses normally call
 * {@link #setControl(Control)} in their constructor and override {@link #getValue()} and
 * {@link #setValue(Object)}. Escape abandons editing, Enter commits if the editor is not in an
 * error state, and focus loss ends editing using {@link #endEditing()}. Enter leaves an editor in
 * an error state open; focus loss and {@code endEditing()} instead close it and discard its value.
 * Error state comes from the owning view's shared status, including both ERROR and FATAL severity.
 * <p>
 * Controls implementing {@link IObservableStatus} receive the table view's status object.
 * {@link ExpandingField} controls require that status to be non-null before editing. Use editors
 * on the JavaFX application thread. Each {@link #open(Object, CellDrawer)} call adds a validation
 * listener to an expanding field, and closing does not remove it, so reopening the same instance
 * accumulates listeners. Prefer a fresh editor instance for each edit.
 * <p>
 * {@link #isEditorNode(Node)} identifies the active control and its descendants so table context-menu
 * handling can leave editor-owned requests with the control. A view that needs to retain rejected
 * input must validate before changing focus or calling {@code endEditing()}, for example through
 * {@link TableView#prepareContextMenu(javafx.scene.input.ContextMenuEvent)}.
 */
abstract public class AbstractCellEditor
{
  private static AbstractCellEditor         m_editorInProgress;     // only one editor can be open across all tables
  private static ChangeListener<String>     m_removeSelectListener; // change listener to remove text selection

  private Control                           m_control;              // primary control that has focus
  private CellDrawer                        m_cell;                 // cell style and position etc
  private EventHandler<? super ScrollEvent> m_viewScrollHandler;    // table view scroll event handler

  /******************************************** open *********************************************/
  /**
   * Opens this editor over the supplied cell and initialises it with the requested value.
   * <p>
   * If any editor is already active, including this instance, returns without changing that edit.
   * The supplied value may be the current cell value or a typed starter value used to begin
   * replacement editing. This method does not call {@link #isValueValid(Object)}; the standard
   * {@link TableView#openEditor(Object)} entry point performs that opening-value check first.
   * <p>
   * Once the control has been placed, configured, and given focus, {@link #setValue(Object)} is
   * called first with the cell's existing value and then with the supplied opening value. Subclasses
   * must support both values. For text controls, an opening value that is a different object from
   * the cell value also installs handling to remove the default text selection; this comparison
   * uses object identity rather than equality.
   * <p>
   * Expanding fields receive the cell's zoomed font, padding and available width. Their text-change
   * listener tests model acceptance only while the shared status severity is {@link Level#INFO};
   * a rejection sets ERROR status and updates the control's style.
   * <p>
   * The table's scroll handler is temporarily removed and restored by {@link #close(boolean)}.
   * Value-conversion failures are propagated without automatically closing the editor.
   *
   * @param value the value to place in the editor
   * @param cell  non-null, prepared cell drawer containing the owning view, geometry, style and
   *              data indexes for the edit
   * @throws IllegalStateException if opening is attempted before an editor control has been set
   * @throws NullPointerException  if opening is attempted with a null cell, or an expanding field
   *                               is given a null table status
   */
  public void open( Object value, CellDrawer cell )
  {
    // do nothing if an editor already open
    if ( m_editorInProgress != null )
      return;

    // open editor - check editor is set
    if ( m_control == null )
      throw new IllegalStateException( "Editor control not set" );

    // set editor position & size
    m_cell = cell;
    m_control.setLayoutX( cell.x - 1 );
    m_control.setLayoutY( cell.y - 1 );
    m_control.setMaxSize( cell.w + 1, cell.h + 1 );
    m_control.setMinSize( cell.w + 1, cell.h + 1 );

    // if control derived from ExpandingField can set min & max width, insets and font
    TableView view = cell.view;
    if ( m_control instanceof ExpandingField field )
    {
      double max = view.getCanvas().getWidth() - cell.x;
      double min = cell.w + 1;
      if ( min > max )
        min = max;
      field.setPadding( cell.getZoomTextInsets() );
      field.setFont( cell.getZoomFont() );
      field.setWidths( min, max );

      // also when text changes, test value (but only if error not already detected)
      field.textProperty().addListener( ( property, oldText, newText ) ->
      {
        if ( m_editorInProgress != null && field.getStatus().getSeverity() == Level.INFO )
        {
          var decline = m_editorInProgress.testValue( m_editorInProgress.getValue() );
          if ( decline == null )
          {
            field.getStatus().setSeverity( Level.INFO );
            field.setStyle( field.getStatus().getStyle() );
          }
          else
          {
            field.getStatus().update( Level.ERROR, decline );
            field.setStyle( field.getStatus().getStyle() );
          }
        }
      } );
    }

    // if control has observable status, set to view observable status
    if ( m_control instanceof IObservableStatus field )
      field.setStatus( cell.view.getStatus() );

    // get copy then remove the table view scroll event handler
    m_viewScrollHandler = cell.view.getOnScroll();
    cell.view.setOnScroll( null );

    // display editor, give focus, and set editor value
    m_editorInProgress = this;
    view.add( m_control );
    m_control.requestFocus();

    // set current cell value first so replacing it with opening value triggers normal checks
    setValue( m_cell.getValue() );
    setValue( value );

    // if editor opening value is not same as cell value, remove default text selection
    if ( m_control instanceof TextInputControl textInput )
      if ( value != m_cell.getValue() )
      {
        // ensure change listener has been created
        if ( m_removeSelectListener == null )
          m_removeSelectListener = new ChangeListener<String>()
          {
            @Override
            public void changed( ObservableValue<? extends String> observable, String oldText, String newText )
            {
              observable.removeListener( m_removeSelectListener );
              ( (TextInputControl) m_editorInProgress.getControl() ).end();
            }
          };

        // remove default text selection (via listener so happens after selection)
        textInput.selectedTextProperty().addListener( m_removeSelectListener );
      }
  }

  /***************************************** isValueValid ****************************************/
  /**
   * Checks whether the supplied opening value passes the control's full-text input filter.
   * <p>
   * For an {@link ExpandingField}, null is accepted and other values are checked using their string
   * representation. For other controls, or before a control is assigned, this returns true.
   * This check does not establish that {@link #setValue(Object)} supports the value's type, that
   * its text parses successfully, or that the table data model accepts it. Subclasses can override
   * this method for stricter opening-value checks; {@link #testValue(Object)} checks model acceptance
   * once the target cell is known.
   * <p>
   * Does not change editor state or status and does not open an editor. Direct callers of
   * {@link #open(Object, CellDrawer)} must request this preflight check themselves if required.
   *
   * @param value candidate opening value
   * @return true if no input-filter check rejects the value
   */
  public boolean isValueValid( Object value )
  {
    // return if value is valid for starting cell editor
    if ( m_control instanceof ExpandingField field )
      return value == null || field.isAllowed( value.toString() );

    return true;
  }

  /******************************************* getValue ******************************************/
  /**
   * Returns the current value from the editor control. Subclasses perform any required conversion
   * from displayed text or selection; this base method performs no validation or conversion.
   *
   * @return current editor value; the default implementation returns null
   */
  public Object getValue()
  {
    // subclasses normally override to return the control's value
    return null;
  }

  /******************************************* setValue ******************************************/
  /**
   * Sets the current value shown by the editor control.
   * Subclasses define supported types, conversions, and null handling. Opening calls this method
   * with both the existing cell value and the requested opening value.
   *
   * @param value value to show in the editor; the default implementation does nothing
   */
  public void setValue( Object value )
  {
    // subclasses normally override to update the control
  }

  /****************************************** testValue ******************************************/
  /**
   * Tests whether the table data model would accept a candidate value for this editor's cell.
   * <p>
   * A target cell must already have been assigned by {@link #open(Object, CellDrawer)}. Uses that
   * drawer's saved data indexes and owning view; it does not remap them from the current focus.
   * Delegates to {@link TableData#testValue(int, int, Object)} without committing the candidate or
   * updating the editor's status.
   *
   * @param value candidate value to validate
   * @return null if accepted, otherwise a message describing why it was rejected
   * @throws NullPointerException if no target cell has been assigned
   */
  public String testValue( Object value )
  {
    // test if data model would accept new value
    int col = m_cell.dataColumn;
    int row = m_cell.dataRow;
    return m_cell.view.getData().testValue( col, row, value );
  }

  /******************************************** close ********************************************/
  /**
   * Closes this active editor and optionally attempts to commit the current value.
   * <p>
   * Call only on the currently active editor. The global active-editor reference is cleared before
   * focus is returned to the table, preventing its focus-loss listener from closing the same edit
   * recursively. Shared status is cleared, the control is removed, and the table's scroll handler
   * is restored before {@link #commit()} runs.
   * A direct call with {@code true} does not check the error status. A failed commit leaves the
   * editor closed; its boolean result is ignored by this method. Exceptions from committing
   * propagate after the editor has been closed.
   *
   * @param commit true to attempt a commit after closing, false to abandon the value
   */
  public void close( boolean commit )
  {
    // clear any error message, remove control from table, and give focus back to table
    m_editorInProgress = null;
    if ( m_cell.view.getStatus() != null )
      m_cell.view.getStatus().clear();
    if ( !m_cell.view.isDisposed() )
      m_cell.view.requestFocus();
    m_cell.view.remove( m_control );
    m_cell.view.setOnScroll( m_viewScrollHandler );

    if ( commit )
      commit();
  }

  /******************************************** commit ********************************************/
  /**
   * Attempts to store the editor value and record the change on the table view's undo stack.
   * <p>
   * A target cell must already have been established by {@link #open(Object, CellDrawer)}.
   * The editor need not remain active: {@link #close(boolean)} invokes this method after removing
   * its control. Uses the drawer's saved data indexes and the current result of {@link #getValue()}.
   * The default implementation constructs a {@link CommandSetValue}, which attempts the model
   * update immediately, then pushes the command only if that update produced a changed value.
   * Model rejection or an unchanged resulting value produces no undo entry.
   * <p>
   * Override this method when the edit should be represented by a different undo command.
   *
   * @return true if an undo command was pushed, false if the model rejected the value or it was unchanged
   */
  protected boolean commit()
  {
    // attempt to commit editor value to data source - override if different undo-command wanted
    TableData data = m_cell.view.getData();
    int dataColumn = m_cell.dataColumn;
    int dataRow = m_cell.dataRow;

    // push new command on undo-stack to update cell value
    var command = new CommandSetValue( data, dataColumn, dataRow, getValue() );
    return m_cell.view.getUndoStack().push( command );
  }

  /***************************************** setControl ******************************************/
  /**
   * Sets the JavaFX control used by this editor and installs shared editor event handling.
   * <p>
   * Must be called before {@link #open(Object, CellDrawer)}. Each call adds focus and keyboard
   * listeners; handlers on a previous control are not removed when replacing it. Configure the
   * control once before opening. These handlers operate on the globally active editor, so the
   * control's editor events must be limited to its own active editing session.
   * <p>
   * Focus loss calls {@link #endEditing()}. Escape calls {@link #close(boolean)} without committing;
   * Enter commits only if {@link #isError()} is false. Both keys are consumed even when an error
   * prevents Enter from closing the editor.
   *
   * @param control non-null primary editor control
   * @throws NullPointerException if {@code control} is null
   */
  public void setControl( Control control )
  {
    // set editor main control
    m_control = control;

    // add listener to end editing if focus lost
    m_control.focusedProperty().addListener( ( property, oldFocus, newFocus ) ->
    {
      if ( !newFocus )
        AbstractCellEditor.endEditing();
    } );

    // add key press event handler to close if escape or enter pressed
    m_control.addEventHandler( KeyEvent.KEY_PRESSED, event ->
    {
      // keep editor commit and cancel keys from reaching table or application handlers
      if ( event.getCode() == KeyCode.ESCAPE )
      {
        event.consume();
        m_editorInProgress.close( false ); // abandon edit
      }
      else if ( event.getCode() == KeyCode.ENTER )
      {
        event.consume();
        if ( !m_editorInProgress.isError() )
          m_editorInProgress.close( true ); // commit edit
      }
    } );
  }

  /***************************************** getControl ******************************************/
  /**
   * Returns the JavaFX control used by this editor.
   *
   * @return primary editor control, or null before one has been assigned
   */
  public Control getControl()
  {
    // return editor main control
    return m_control;
  }

  /****************************************** endEditing *****************************************/
  /**
   * Ends the globally active edit, committing its value unless {@link #isError()} reports an
   * error. An error closes the editor and discards its value; it does not retain invalid input.
   * Does nothing when no editor is active. An attempted commit can still be rejected by the model,
   * and the editor remains closed in that case.
   */
  public static void endEditing()
  {
    // if there is a currently active editor, close it
    if ( m_editorInProgress != null )
      m_editorInProgress.close( !m_editorInProgress.isError() );
  }

  /****************************************** endEditing *****************************************/
  public static void endEditing( TableView view )
  {
    // close the active editor only if it belongs to the view being retired
    if ( m_editorInProgress != null && m_editorInProgress.m_cell.view == view )
      endEditing();
  }

  /**************************************** isEditorNode *****************************************/
  /**
   * Tests whether a node is the active editor control or one of its descendants, following the
   * {@link Node#getParent()} chain. Supports routing editor-owned context menus without validating,
   * closing or changing focus. Nodes in separately owned popups are not included unless their
   * parent chain reaches the editor control.
   *
   * @param node the possible editor control or descendant, or null
   * @return true if the node is the active control or its descendant; false for null, unrelated
   *         nodes or no active editor
   */
  public static boolean isEditorNode( Node node )
  {
    // leave requests from an active editor or its skin children with that editor
    if ( m_editorInProgress == null )
      return false;
    for ( ; node != null; node = node.getParent() )
      if ( node == m_editorInProgress.m_control )
        return true;
    return false;
  }

  /******************************************* isError *******************************************/
  /**
   * Returns whether this editor's owning view has ERROR or FATAL status. Reads the shared view
   * status rather than independently parsing the editor value or testing model acceptance.
   * A target cell must already have been established by {@link #open(Object, CellDrawer)}.
   *
   * @return {@link Boolean#TRUE} for error/fatal status, or {@link Boolean#FALSE} otherwise,
   *         including when no status object is assigned; never null
   * @throws NullPointerException if no target cell has been assigned
   */
  public Boolean isError()
  {
    // return if editor in error state
    return m_cell.view.getStatus() == null ? false : m_cell.view.getStatus().isError();
  }

}
