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

package rjc.table.view;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.geometry.Orientation;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.ContextMenu;
import javafx.scene.input.ContextMenuEvent;
import javafx.scene.input.MouseButton;
import rjc.table.Utils;
import rjc.table.data.TableData;
import rjc.table.data.TableData.DataChange;
import rjc.table.signal.IListener;
import rjc.table.signal.ISignal;
import rjc.table.signal.ObservablePosition;
import rjc.table.signal.ObservableStatus;
import rjc.table.signal.ObservableStatus.Level;
import rjc.table.undo.IUndoCommand;
import rjc.table.undo.UndoStack;
import rjc.table.view.axis.TableAxis;
import rjc.table.view.cell.CellDrawer;
import rjc.table.view.cursor.AbstractCursor;
import rjc.table.view.cursor.Cursors;
import rjc.table.view.cursor.ITableViewCursor;
import rjc.table.view.cursor.RowReorderCursor;
import rjc.table.view.cursor.SelectCursor;
import rjc.table.view.editor.AbstractCellEditor;
import rjc.table.view.events.KeyPressed;
import rjc.table.view.events.KeyTyped;

/*************************************************************************************************/
/************** Base class for scrollable table-view to visualise a table-data model *************/
/*************************************************************************************************/

/**
 * A scrollable table view component for visualising and interacting with tabular data models.
 * 
 * <p>
 * TableView extends {@link TableViewComponents} to provide a complete table visualisation
 * system with support for scrolling, selection, editing, zooming, and user interaction through
 * mouse and keyboard events. The view is backed by a {@link TableData} model which provides
 * the table's size and content.
 * </p>
 * 
 * <p>
 * <b>Key Features:</b>
 * </p>
 * <ul>
 * <li>Automatic synchronisation with underlying data model changes</li>
 * <li>Efficient partial redrawing for modified cells, rows, or columns</li>
 * <li>Customisable cell rendering via {@link CellDrawer}</li>
 * <li>Optional cell editing support via {@link AbstractCellEditor}</li>
 * <li>Mouse-based selection and interaction</li>
 * <li>Keyboard navigation and shortcuts</li>
 * <li>Horizontal and vertical scrollbars, with vertical mouse-wheel scrolling</li>
 * <li>Zoom functionality</li>
 * <li>Context menu support</li>
 * </ul>
 * 
 * <p>
 * <b>Architecture:</b>
 * </p>
 * <p>
 * The table view consists of several coordinated components:
 * </p>
 * <ul>
 * <li><b>Canvas</b> - renders the visible cells, headers and overlay</li>
 * <li><b>Axes</b> - manage column and row sizing, positioning and visibility</li>
 * <li><b>Scrollbars</b> - control which portion of the table is visible</li>
 * <li><b>Selection</b> - tracks selected cells and ranges</li>
 * <li><b>Cursor</b> - handles mouse interaction modes</li>
 * <li><b>Positions</b> - track focus, select, and mouse cell positions</li>
 * </ul>
 * <p>
 * Each view owns a context-menu handler for target resolution, popup selection, placement and
 * popup lifetime. The view retains validation, editor completion and subclass hooks. Mouse requests
 * preserve selected groups or synchronously select a new target; keyboard requests classify the
 * complete visible selection without changing cell focus, anchor or pointer position.
 * </p>
 * 
 * <p>
 * <b>Data Synchronisation:</b>
 * </p>
 * <p>
 * The view automatically listens to the data model and updates efficiently:
 * </p>
 * <ul>
 * <li>Individual cell changes trigger single cell redraws</li>
 * <li>Row/column changes trigger row/column redraws</li>
 * <li>Table-wide changes trigger full redraws</li>
 * <li>Row/column count changes trigger layout recalculation</li>
 * </ul>
 * 
 * <p>
 * <b>Customisation:</b>
 * </p>
 * <p>
 * Subclasses can customise behaviour by overriding:
 * </p>
 * <ul>
 * <li>{@link #getCellDrawer()} - to provide custom cell rendering</li>
 * <li>{@link #getCellEditor(CellDrawer)} - to enable cell editing</li>
 * <li>{@link #prepareContextMenu(ContextMenuEvent)}, {@link #contextMenuSelectionChanged(int, int)},
 * {@link #buildContextMenu(int, int, boolean)} - to customise context menus while retaining
 * the shared targeting, selection and popup lifecycle. A full override of
 * {@link #openContextMenu(ContextMenuEvent)} takes responsibility for that lifecycle.</li>
 * <li>{@link #addDataListeners()}, {@link #addMouseHandlers()}, {@link #addEventHandlers()}
 * - to add additional event handling</li>
 * </ul>
 * 
 * <p>
 * <b>Thread Safety:</b>
 * </p>
 * <p>
 * This class is not thread-safe and must be used only on the JavaFX Application Thread.
 * Data model signals should be fired on the JavaFX thread to avoid threading violations.
 * </p>
 * 
 * <p>
 * <b>Example Usage:</b>
 * </p>
 * 
 * <pre>{@code
 * TableData data = new MyTableData();
 * UndoStack undoStack = new UndoStack();
 * TableView view = new TableView( data, "myTable", undoStack );
 * 
 * // Add to scene
 * Scene scene = new Scene( view, 800, 600 );
 * stage.setScene( scene );
 * }</pre>
 * 
 * @see TableViewComponents
 * @see TableData
 * @see CellDrawer
 * @see AbstractCellEditor
 */
public class TableView extends TableViewComponents
{
  // request for a row drop, expressed in pre-move view indexes
  public record RowDrop( List<Integer> selectedViewRows, int insertionViewIndex, int targetViewRow,
      boolean afterTarget )
  {
    /**************************************** constructor ******************************************/
    public RowDrop
    {
      // keep the selection snapshot independent of subsequent changes to the supplied list
      selectedViewRows = List.copyOf( selectedViewRows );
    }
  }

  // applies an accepted row drop and returns its already-executed undo command
  @FunctionalInterface
  public interface RowDropHandler
  {
    /****************************************** handleDrop *****************************************/
    // return null for a rejected drop or no-op, leaving the model unchanged
    IUndoCommand handleDrop( RowDrop drop );

    /***************************************** previewRows ****************************************/
    // return ascending, distinct view rows to highlight, including any hidden source rows
    default List<Integer> previewRows( List<Integer> selectedViewRows )
    {
      // keep ordinary selection drawing for handlers that supply no preview
      return List.of();
    }
  }

  private static final Object                         BUSY_CURSOR_OWNER = new Object();      // scene property for the current wait cursor owner
  private static final List<WeakReference<TableView>> m_views           = new ArrayList<>(); // registered views on the FX thread

  private final List<Runnable>                        m_removeListeners = new ArrayList<>(); // detach actions for this view
  private boolean                                     m_disposed;                            // permanently retired view
  private TableData                                   m_data;                                // data-model for table size and contents
  TableContextMenuBuilder                             m_contextMenuBuilder;                  // per-view context menu builder
  private final TableContextMenuHandler               m_contextMenuHandler;                  // menu targeting and popup lifetime
  private Object                                      m_busyOperation;                       // token of this view's active busy operation
  private ObservableStatus                            m_busyStatus;                          // status where this operation started
  private Scene                                       m_busyScene;                           // scene whose cursor was set to busy by this view
  private ITableViewCursor                            m_primaryCursor;                       // active primary gesture cursor
  private RowDropHandler                              m_rowDropHandler;                      // optional application handler for row drops
  private boolean                                     m_ignoreContextMenu;                   // suppress popup during primary gesture
  private long                                        m_selectRevision;                      // latest select-cell or menu revision
  private long                                        m_selectionRevision;                   // latest explicit selection revision

  /**************************************** constructor ******************************************/
  /**
   * Constructs a view bound to the supplied data model with a private undo stack by default.
   * Call {@link #setUndostack(UndoStack)} during setup to supply a shared stack before any
   * code calls {@link #getUndoStack()}.
   *
   * @param data the table data model containing size and content information
   * @param name the identifier name for this table view
   * @throws NullPointerException if data is null
   */
  public TableView( TableData data, String name )
  {
    // leave the stack available for setup until it is first requested
    this( data, name, null, false );
  }

  /**************************************** constructor ******************************************/
  /**
   * Constructs a view bound to the supplied data model and assigns its node identifier. Assembles
   * components, then installs data, mouse and other event handling through the corresponding
   * overridable setup methods. Those overrides run before subclass construction has completed.
   *
   * @param data      the table data model containing size and content information
   * @param name      the identifier name for this table view
   * @param undoStack the application-supplied undo stack, shared by views of the same data
   * @throws NullPointerException if data or undoStack is null
   */
  public TableView( TableData data, String name, UndoStack undoStack )
  {
    // require the application's stack before running any view setup
    this( data, name, undoStack, true );
  }

  /**************************************** constructor ******************************************/
  private TableView( TableData data, String name, UndoStack undoStack, boolean requireUndoStack )
  {
    // bind any supplied stack before overridable setup can access it
    super( requireUndoStack ? Objects.requireNonNull( undoStack, "UndoStack must not be null" ) : undoStack );

    // validate data parameter is not null
    if ( data == null )
      throw new NullPointerException( "TableData must not be null" );
    m_data = data;
    m_contextMenuHandler = new TableContextMenuHandler( this );
    setId( name );

    // assemble view components and add listeners & event handlers
    assembleView();
    addDataListeners();
    addMouseHandlers();
    addEventHandlers();

    // register after the view has assembled its axes and installed its handlers
    m_views.removeIf( reference -> reference.get() == null );
    m_views.add( new WeakReference<>( this ) );
  }

  /**************************************** getAxesForData ***************************************/
  public static List<TableAxis> getAxesForData( TableData data, Orientation orientation )
  {
    // take a fresh snapshot of registered axes for this model on the JavaFX thread
    var axes = new ArrayList<TableAxis>();
    var entries = m_views.iterator();
    while ( entries.hasNext() )
    {
      TableView view = entries.next().get();
      if ( view == null )
        entries.remove();
      else if ( view.m_data == data )
        axes.add( orientation == Orientation.HORIZONTAL ? view.getColumnsAxis() : view.getRowsAxis() );
    }
    return axes;
  }

  /***************************************** isDisposed ******************************************/
  public final boolean isDisposed()
  {
    // expose retirement to queued work that can outlive its registration
    return m_disposed;
  }

  /******************************************* dispose *******************************************/
  // permanently retire the view on the JavaFX thread between commands, outside signal delivery
  public final void dispose()
  {
    // mark retirement before closing an editor or popup whose callbacks may re-enter this view
    if ( m_disposed )
      return;
    if ( !Platform.isFxApplicationThread() )
      throw new IllegalStateException( "Dispose the table view on the JavaFX application thread" );

    m_disposed = true;
    m_views.removeIf( reference ->
    {
      TableView view = reference.get();
      return view == null || view == this;
    } );

    try
    {
      AbstractCellEditor.endEditing( this );
    }
    finally
    {
      // detach only this view's subscriptions, including both axes' count and zoom subscriptions
      m_removeListeners.forEach( Runnable::run );
      m_removeListeners.clear();
      getColumnsAxis().dispose();
      getRowsAxis().dispose();
      getHorizontalScrollBar().dispose();
      getVerticalScrollBar().dispose();
      finishBusyState( m_busyOperation, Level.INFO, null );

      // release the popup and gesture before clearing input handlers
      m_contextMenuHandler.hideContextMenu();
      cancelRowDrop();
      AbstractCursor.releaseView( this );
      m_primaryCursor = null;
      getCanvas().getOverlay().setOnMouseMoved( null );
      getCanvas().getOverlay().setOnMouseExited( null );
      setOnMousePressed( null );
      setOnMouseDragged( null );
      setOnMouseReleased( null );
      setOnMouseClicked( null );
      setOnContextMenuRequested( null );
      setOnScroll( null );
      setOnKeyPressed( null );
      setOnKeyTyped( null );

      // retire only obsolete commands from the shared history after detaching the view
      getUndoStack().removeObsolete();
    }
  }

  /******************************************* listen ********************************************/
  protected final void listen( ISignal source, IListener listener )
  {
    // retain the exact subscription so subclasses can tie listeners to this view's lifetime
    source.addListener( listener );
    m_removeListeners.add( () -> source.removeListener( listener ) );
  }

  /***************************************** listenLater *****************************************/
  private void listenLater( ISignal source, IListener listener )
  {
    // guard callbacks already queued before this subscription is removed
    IListener guarded = ( sender, msg ) ->
    {
      if ( !m_disposed )
        listener.slot( sender, msg );
    };
    source.addLaterListener( guarded );
    m_removeListeners.add( () -> source.removeListener( guarded ) );
  }

  /******************************************* listen ********************************************/
  private <T> void listen( ObservableValue<T> source, ChangeListener<? super T> listener )
  {
    // keep the source and listener together, including derived observable properties
    source.addListener( listener );
    m_removeListeners.add( () -> source.removeListener( listener ) );
  }

  /*************************************** setRowDropHandler *************************************/
  public void setRowDropHandler( RowDropHandler handler )
  {
    // register the application handler or restore built-in reordering with null
    m_rowDropHandler = handler;
  }

  /*************************************** getRowDropHandler *************************************/
  public RowDropHandler getRowDropHandler()
  {
    // return the handler to capture when the next row gesture begins
    return m_rowDropHandler;
  }

  /******************************************* resize ********************************************/
  /**
   * Called by the layout system when this node should be resized to the specified dimensions.
   * <p>
   * Updates the standard Region size properties before refreshing the integer drawing extents.
   * Recalculates component layout only if the integer allocated width or height changes; fractional
   * dimensions are still retained by the underlying Region.
   *
   * @param width  the target layout width
   * @param height the target layout height
   */
  @Override
  public void resize( double width, double height )
  {
    // update both allocated dimensions before laying out integer drawing extents
    int oldWidth = getPixelWidth();
    int oldHeight = getPixelHeight();
    super.resize( width, height );
    if ( !m_disposed && ( oldWidth != getPixelWidth() || oldHeight != getPixelHeight() ) )
      updateLayout();
  }

  /************************************** addDataListeners ***************************************/
  /**
   * Adds content-change listeners that map data indexes to view indexes for redraw, plus count-change
   * listeners that invoke {@link #tableModified()}. Called during construction; overrides should
   * retain the superclass setup when extending the standard model synchronisation.
   */
  protected void addDataListeners()
  {
    // react to data-model signals; convert data indices to view indices
    listen( getData(), ( _, msg ) ->
    {
      if ( msg[0] instanceof DataChange change )
        switch ( change )
        {
          case WHOLE_TABLE -> {
            // a whole-table refresh can replace rows without changing the count or view mapping
            cancelRowDrop();
            redraw();
          }
          case COLUMN_VALUES -> {
            int viewColumn = getColumnsAxis().getViewIndex( (int) msg[1] );
            getCanvas().redrawColumn( viewColumn );
          }
          case ROW_VALUES -> {
            int viewRow = getRowsAxis().getViewIndex( (int) msg[1] );
            getCanvas().redrawRow( viewRow );
          }
          case CELL_VALUE -> {
            int viewColumn = getColumnsAxis().getViewIndex( (int) msg[1] );
            int viewRow = getRowsAxis().getViewIndex( (int) msg[2] );
            getCanvas().redrawCell( viewColumn, viewRow );
          }
        }
    } );

    // react to structural changes (column/row count)
    listen( getData().columnCountProperty(), ( _, _ ) -> tableModified() );
    listen( getData().rowCountProperty(), ( _, _ ) ->
    {
      cancelRowDrop();
      tableModified();
    } );
  }

  /************************************** addMouseHandlers ***************************************/
  /**
   * Installs movement/exit handlers on the canvas overlay and button, context-menu and vertical
   * wheel handlers on the view. Primary press selects the gesture cursor used for subsequent drag
   * and release dispatch. Secondary events do not enter primary selection/resize/reorder handlers;
   * menu opening occurs through the separate context-menu request event.
   *
   * <p>
   * Called during construction. Overrides extending these interactions should preserve the
   * superclass handlers and delegate retained events once.
   * </p>
   */
  protected void addMouseHandlers()
  {
    // react to mouse move events on table body top node (is the overlay)
    var overlay = getCanvas().getOverlay();
    Consumer<List<Integer>> showPreview = overlay::setRowDropPreview;
    overlay.setOnMouseMoved( event ->
    {
      // update the mouse cell position based on pixel coordinates
      event.consume();
      int x = (int) event.getX();
      int y = (int) event.getY();
      getMouseCell().setXY( x, y, true );
    } );

    // invalidate the mouse cell position if mouse exits the view
    overlay.setOnMouseExited( event -> getMouseCell().setInvalid() );

    // react to mouse button pressed events
    setOnMousePressed( event ->
    {
      // secondary events belong to the native popup lifecycle and must not change primary gesture state
      if ( event.getButton() == MouseButton.SECONDARY )
      {
        m_ignoreContextMenu = m_primaryCursor != null || event.isPrimaryButtonDown();
        return;
      }
      if ( event.getButton() != MouseButton.PRIMARY )
        return;

      // register a custom press before focus listeners can change the view or its data
      if ( getCursor() instanceof RowReorderCursor cursor )
      {
        var handler = getRowDropHandler();
        if ( handler != null )
        {
          if ( cursor.startRowDrop( event, handler ) )
          {
            m_primaryCursor = cursor;
            requestFocus();
          }
          return;
        }
      }

      // delegate other presses to their cursor
      if ( getCursor() instanceof ITableViewCursor cursor )
      {
        cursor.handlePressed( event );
        // a hover press may have switched to a selection cursor
        m_primaryCursor = getCursor() instanceof ITableViewCursor active ? active : cursor;
      }
      else
      {
        // ensure view has focus
        requestFocus();
        event.consume();
      }
    } );

    // react to mouse dragged events (mouse moved whilst mouse button down)
    setOnMouseDragged( event ->
    {
      // delegate to cursor for drag handling (typically for selections)
      if ( !event.isPrimaryButtonDown() || m_primaryCursor == null )
        return;
      if ( m_primaryCursor instanceof RowReorderCursor cursor && cursor.ownsRowDrop( this ) )
      {
        try
        {
          if ( !cursor.dragRowDrop( event, showPreview ) )
            cancelRowDrop();
        }
        catch ( RuntimeException | Error failure )
        {
          // an application preview that fails cannot leave a custom drop armed
          cancelRowDrop();
          throw failure;
        }
      }
      else
        m_primaryCursor.handleDragged( event );
    } );

    // react to mouse button released events
    setOnMouseReleased( event ->
    {
      // delegate to cursor to complete any drag or press operations
      if ( event.getButton() == MouseButton.PRIMARY && m_primaryCursor != null )
      {
        var cursor = m_primaryCursor;
        endPrimaryGesture();
        cursor.handleReleased( event );
      }
    } );

    // react to mouse mouse button clicked events
    setOnMouseClicked( event ->
    {
      // delegate to cursor for click handling (e.g. cell selection)
      if ( event.getButton() == MouseButton.PRIMARY && getCursor() instanceof ITableViewCursor cursor )
        cursor.handleClicked( event );
    } );

    // react to context-menu request events
    setOnContextMenuRequested( event -> openContextMenu( event ) );

    // react to mouse wheel scroll events
    setOnScroll( event ->
    {
      // scroll up or down depending on mouse wheel scroll direction
      var scrollbar = getVerticalScrollBar();
      event.consume();
      if ( scrollbar.isVisible() )
      {
        // scroll up when wheel scrolls up (positive delta)
        if ( event.getDeltaY() > 0 )
        {
          scrollbar.finishAnimation();
          scrollbar.decrement();
        }
        else
        {
          // scroll down when wheel scrolls down (negative delta)
          scrollbar.finishAnimation();
          scrollbar.increment();
        }
      }
    } );
  }

  /************************************** addEventHandlers ***************************************/
  /**
   * Adds various event handlers for focus, visibility, size changes, scrolling, selection,
   * zoom and keyboard input. These handlers coordinate the view's response to user actions
   * and system events.
   *
   * <p>
   * Select-cell changes queue area updates with position and selection revisions, so synchronous
   * menu preparation or later commands can invalidate obsolete work. Selection redraw remains
   * deferred. Mouse-position changes update the endpoint only for the active primary cursor.
   * </p>
   *
   * <p>
   * Called during construction; overrides extending the standard behaviour should retain the
   * superclass listener and keyboard-handler setup.
   * </p>
   */
  protected void addEventHandlers()
  {
    // cancel if the view changes scenes or its scene changes windows
    listen( sceneProperty(), ( _, _, _ ) -> cancelRowDrop() );
    listen( sceneProperty().flatMap( Scene::windowProperty ), ( _, _, _ ) -> cancelRowDrop() );

    // react to losing & gaining focus and visibility
    listen( focusedProperty(), ( property, oldFocus, newFocus ) -> redraw() );
    listen( visibleProperty(), ( property, oldVisibility, newVisibility ) ->
    {
      // clear status and update layout when visibility changes
      if ( getStatus() != null )
        getStatus().clear();
      updateLayout();
      redraw();
    } );

    // CSS and child layout determine scrollbar thickness, including after the first table resize
    listen( getVerticalScrollBar().widthProperty(), ( property, oldWidth, newWidth ) -> updateLayout() );
    listen( getHorizontalScrollBar().heightProperty(), ( property, oldHeight, newHeight ) -> updateLayout() );

    // defer axis-driven layout until both axes have invalidated their zoom caches
    listenLater( getColumnsAxis().getTotalPixelsProperty(), ( sender, msg ) -> updateLayout() );
    listenLater( getRowsAxis().getTotalPixelsProperty(), ( sender, msg ) -> updateLayout() );

    // react to scroll bar position value changes
    listen( getHorizontalScrollBar().valueProperty(), ( property, oldValue, newValue ) -> tableModified() );
    listen( getVerticalScrollBar().valueProperty(), ( property, oldValue, newValue ) -> tableModified() );

    // react to select-cell position and changes to cell selections
    listen( getSelection(), ( sender, msg ) -> m_selectionRevision++ );
    listen( getSelectCell(), ( sender, msg ) ->
    {
      long selectRevision = ++m_selectRevision;
      long selectionRevision = m_selectionRevision;
      Platform.runLater( () ->
      {
        // a synchronous menu selection or later command must not be overwritten by an old notification
        if ( m_disposed || selectRevision != m_selectRevision || selectionRevision != m_selectionRevision )
          return;
        getSelection().update();

        // mouse selection has its own scrolling behaviour
        if ( getCursor() instanceof SelectCursor == false )
          scrollTo( getSelectCell() );
      } );
    } );
    listenLater( getSelection(), ( sender, msg ) ->
    {
      // redraw headers and overlay to reflect new selection state
      getCanvas().redrawColumn( TableAxis.HEADER );
      getCanvas().redrawRow( TableAxis.HEADER );
      getCanvas().redrawOverlay();
    } );

    // react to mouse cell-position as might be used for selecting
    listen( getMouseCell(), ( sender, msg ) ->
    {
      // notify cursor to check if selection position should be updated
      if ( m_primaryCursor != null )
        m_primaryCursor.checkSelectPosition();
    } );

    // react to zoom values changes
    listen( getZoom(), ( sender, msg ) -> tableModified() );

    // react to keyboard events
    setOnKeyPressed( new KeyPressed() );
    setOnKeyTyped( new KeyTyped() );
  }

  /*************************************** rowMappingChanged *************************************/
  void rowMappingChanged()
  {
    // keep the gesture if the remapping leaves the captured source and target rows in place
    if ( m_primaryCursor instanceof RowReorderCursor cursor && cursor.hasStaleRowDrop( this ) )
      cancelRowDrop();
  }

  /**************************************** cancelRowDrop ****************************************/
  private void cancelRowDrop()
  {
    // cancel only the custom gesture owned by this view
    if ( m_primaryCursor instanceof RowReorderCursor cursor && cursor.ownsRowDrop( this ) )
    {
      cursor.clearRowDrop();
      endPrimaryGesture();
    }
  }

  /*************************************** endPrimaryGesture *************************************/
  private void endPrimaryGesture()
  {
    // disarm the view and restore ordinary drawing on release or cancellation
    m_primaryCursor = null;
    getCanvas().getOverlay().setRowDropPreview( List.of() );
  }

  /**************************************** tableModified ****************************************/
  /**
   * Handles actions needed when the table view has been modified, typically due to scrolling
   * or zooming. Requests redraw, schedules mouse-position revalidation, ends the globally active
   * editor through {@link AbstractCellEditor#endEditing()}, and notifies the current table cursor.
   * Editor completion therefore uses the normal commit-or-discard policy, including for errors.
   */
  private void tableModified()
  {
    // ignore changes while this view is being retired
    if ( m_disposed )
      return;
    redraw();

    // revalidate mouse cell position in case it's now invalid
    getMouseCell().revalidatePosition();

    // end any active cell editing as view state has changed
    AbstractCellEditor.endEditing();

    // refresh the custom row marker through the cursor that owns the primary gesture
    if ( m_primaryCursor instanceof RowReorderCursor cursor && cursor.refreshRowDrop( this ) )
      return;

    // notify cursor that table has been modified
    if ( m_primaryCursor != null )
      m_primaryCursor.tableModified();
  }

  /******************************************* redraw ********************************************/
  /**
   * Requests a complete redraw of the visible table including headers, body cells and overlay.
   */
  public void redraw()
  {
    // request redraw of full visible table (headers and body) including overlay
    getCanvas().redraw();
  }

  /****************************************** getData ********************************************/
  /**
   * Returns the table data model that provides size and content information for this view.
   * 
   * @return the table data model
   */
  public TableData getData()
  {
    // return data model for table-view
    return m_data;
  }

  /**************************************** getCellDrawer ****************************************/
  /**
   * Creates and returns a new cell drawer instance responsible for rendering cells on the canvas.
   * The drawer also provides cell geometry, value and styling when opening an editor. The default
   * implementation creates a fresh drawer; subclasses may supply customised drawing behaviour.
   * 
   * @return a new cell drawer instance
   */
  public CellDrawer getCellDrawer()
  {
    // return a new cell drawer instance responsible for drawing the cells on canvas
    return new CellDrawer();
  }

  /**************************************** getCellEditor ****************************************/
  /**
   * Returns an appropriate cell editor for the specified cell, or null if the cell is read-only.
   * Subclasses should override this method to provide cell editing capabilities.
   * 
   * @param cell the cell drawer containing cell information and rendering state
   * @return a cell editor for the specified cell, or null if editing is not supported
   */
  public AbstractCellEditor getCellEditor( CellDrawer cell )
  {
    // return cell editor for specified cell (or null if cell is read-only)
    return null;
  }

  /***************************************** openEditor ******************************************/
  /**
   * Prepares a drawer for the current focus cell, obtains its editor and opens it if
   * {@link AbstractCellEditor#isValueValid(Object)} accepts the supplied starting value. Focus must
   * already identify a valid body cell. A null editor or rejected opening value leaves editing
   * unchanged; this preflight is not a model-acceptance or commit check.
   *
   * <p>
   * Does not finish another active edit first: {@link AbstractCellEditor#open(Object, CellDrawer)}
   * declines to open while an editor is active. Editor-specific conversion failures propagate.
   * </p>
   * 
   * @param value the existing cell value or a typed starter value for replacement editing
   */
  public void openEditor( Object value )
  {
    // a retired view cannot open another editor
    if ( m_disposed )
      return;

    // create cell drawer for focus cell position
    var cell = getCellDrawer();
    cell.setIndex( this, getFocusCell().getColumn(), getFocusCell().getRow() );
    cell.getValueVisual();

    // obtain appropriate editor and open it if value is valid
    var editor = getCellEditor( cell );
    if ( editor != null && editor.isValueValid( value ) )
      editor.open( value, cell );
  }

  /****************************************** scrollTo *******************************************/
  /**
   * Scrolls each axis independently to reveal its coordinate when that coordinate is a valid body
   * index. Header, invalid and beyond-count coordinates are ignored for that axis. Resulting scroll
   * changes use the normal {@link #tableModified()} path and may finish an active editor.
   * 
   * @param position the non-null view-coordinate position to reveal
   */
  public void scrollTo( ObservablePosition position )
  {
    // scroll horizontally if column is valid and not already visible
    int column = position.getColumn();
    if ( column >= TableAxis.FIRSTCELL && column < getData().getColumnCount() )
      getHorizontalScrollBar().scrollToShowIndex( column );

    // scroll vertically if row is valid and not already visible
    int row = position.getRow();
    if ( row >= TableAxis.FIRSTCELL && row < getData().getRowCount() )
      getVerticalScrollBar().scrollToShowIndex( row );
  }

  /*************************************** openContextMenu ***************************************/
  /**
   * Validates a context-menu request, prepares its selection, and replaces the table's popup.
   * Mouse requests use the specified screen coordinates; keyboard requests use the selection
   * region and focus without moving the pointer or scrolling. Override the narrower preparation,
   * selection-notification and construction hooks to retain this shared lifecycle.
   *
   * <p>
   * Editor-owned requests and mouse requests outside the canvas are left unhandled. Requests
   * during an active primary gesture are consumed without opening a replacement popup. Other table
   * requests are consumed, validated and dismiss the old popup, including when rejected or when
   * construction returns no items. Validation precedes default editor completion and focus changes.
   * </p>
   *
   * <p>
   * Targets are resolved after editing completes. New mouse selections are established before
   * construction; keyboard requests preserve selection and use a selected header member or usable
   * body focus for targeting. Keyboard placement is clamped to the canvas without scrolling.
   * </p>
   * 
   * @param event the context menu event containing screen coordinates
   */
  public void openContextMenu( ContextMenuEvent event )
  {
    // a retired view cannot open a new popup
    if ( m_disposed )
      return;

    boolean keyboard = event.isKeyboardTrigger();
    if ( event.getTarget() instanceof Node node && AbstractCellEditor.isEditorNode( node ) )
      return;
    if ( keyboard && getScene() != null && AbstractCellEditor.isEditorNode( getScene().getFocusOwner() ) )
      return;

    // preserve an actual primary gesture, including when a second button is pressed
    if ( m_primaryCursor != null || ( !keyboard && m_ignoreContextMenu ) )
    {
      event.consume();
      return;
    }

    // ignore scrollbars and outside requests before validation can commit an editor
    if ( !keyboard && !m_contextMenuHandler.isOnCanvas( screenToLocal( event.getScreenX(), event.getScreenY() ) ) )
      return;
    event.consume();
    boolean permitted = prepareContextMenu( event );
    m_contextMenuHandler.hideContextMenu();
    if ( !permitted )
      return;

    AbstractCellEditor.endEditing();
    requestFocus();
    m_selectRevision++;
    m_contextMenuHandler.open( event );
  }

  /************************************* prepareContextMenu **************************************/
  /**
   * Validates an accepted table-menu request before default editor completion, focus acquisition
   * or selection preparation. The default implementation permits it. Overrides may finish a valid
   * edit or reject invalid input that must remain open; targeting is resolved afterwards so changes
   * to layout or index ordering are respected.
   *
   * @param event the table request, already consumed by {@link #openContextMenu(ContextMenuEvent)}
   * @return true to continue; false to dismiss the previous table popup and stop processing
   */
  protected boolean prepareContextMenu( ContextMenuEvent event )
  {
    // specialised views may reject a request while keeping invalid editor input intact
    return true;
  }

  /******************************** contextMenuSelectionChanged **********************************/
  /**
   * Notifies subclasses after a mouse menu request synchronously replaces selection and before
   * menu construction. Not called for preserved selections or keyboard requests. The default does
   * nothing; overrides can record selection origin without replacing the common selection policy.
   *
   * @param viewRow    the trigger row view index, or {@link TableAxis#HEADER} for a column header
   * @param viewColumn the trigger column view index, or {@link TableAxis#HEADER} for a row header
   */
  protected void contextMenuSelectionChanged( int viewRow, int viewColumn )
  {
    // subclasses may record the origin of a newly created selection
  }

  /************************************** buildContextMenu ***************************************/
  /**
   * Constructs contents for a resolved request after validation, editor completion and selection
   * preparation. The default creates a {@link TableContextMenu} using explicit coordinates and
   * the configured builder. Coordinates identify the menu region and do not themselves grant a
   * selection-only command a fallback target.
   *
   * <p>
   * Overrides supply contents; the shared lifecycle owns display, dismissal and event consumption.
   * Return a fresh menu for the request, or null/an empty menu to suppress display.
   * </p>
   *
   * @param viewRow         the body row index or header/trailing-space sentinel
   * @param viewColumn      the body column index or header/trailing-space sentinel
   * @param keyboardTrigger true for a keyboard request; false for a mouse request
   * @return the constructed menu, or null to suppress display
   */
  protected ContextMenu buildContextMenu( int viewRow, int viewColumn, boolean keyboardTrigger )
  {
    return new TableContextMenu( this, viewRow, viewColumn );
  }

  /**************************************** setBusyState *****************************************/
  /**
   * Sets the busy state of the scene containing this table-view, updating the mouse cursor and
   * observable status accordingly.
   *
   * <p>
   * When entering busy state, this node's own cursor is cleared ({@code null}) so the
   * scene-level wait cursor takes visual precedence. On exit, the scene cursor is set to its
   * default and {@link #getMouseCell()} schedules a hover-cursor refresh using stored coordinates.
   *
   * @param busy    {@code true} to enter busy state; {@code false} to leave it
   * @param message the status message to display, or null for no message
   */
  public void setBusyState( boolean busy, String message )
  {
    // allow synchronous callers to start and finish their current busy state
    if ( busy )
      beginBusyState( message );
    else if ( m_busyOperation != null )
      finishBusyState( m_busyOperation, Level.INFO, message );
    else if ( !m_disposed )
    {
      getMouseCell().revalidateCursor();
      if ( getStatus() != null )
        getStatus().update( Level.INFO, message );
    }
  }

  /**************************************** beginBusyState ***************************************/
  public final Object beginBusyState( String message )
  {
    // capture the cursor and status owners so asynchronous completion can be matched
    if ( m_disposed )
      throw new IllegalStateException( "Cannot start a busy operation on a disposed view" );

    var previousStatus = m_busyStatus;
    var previousOperation = m_busyOperation;
    var previousScene = m_busyScene;
    var scene = getScene();
    var status = getStatus();
    var operation = new Object();
    m_busyOperation = operation;
    m_busyStatus = status;
    m_busyScene = scene;

    // publish ownership before changing properties whose listeners can start another operation
    if ( previousScene != scene )
      clearBusyCursor( previousScene, previousOperation );
    if ( previousStatus != null && previousStatus != status )
      previousStatus.endBusy( previousOperation, Level.INFO, null );

    if ( isBusyOperation( operation ) )
      setCursor( null );
    if ( scene != null && isBusyOperation( operation ) )
    {
      scene.getProperties().put( BUSY_CURSOR_OWNER, operation );
      if ( isBusyOperation( operation ) )
        scene.setCursor( Cursors.WAIT );
    }
    if ( status != null && isBusyOperation( operation ) )
      status.beginBusy( operation, message );
    return operation;
  }

  /*************************************** isBusyOperation ***************************************/
  public final boolean isBusyOperation( Object operation )
  {
    // only the most recent operation for this view may deliver results
    return operation != null && m_busyOperation == operation && !m_disposed;
  }

  /*************************************** finishBusyState ***************************************/
  public final void finishBusyState( Object operation, Level severity, String message )
  {
    // finish only the matching operation, including when disposal cancels it
    if ( operation == null || m_busyOperation != operation )
      return;

    // clear the saved state before publishing changes that can start another operation
    var scene = m_busyScene;
    var status = m_busyStatus;
    m_busyScene = null;
    m_busyStatus = null;
    m_busyOperation = null;

    clearBusyCursor( scene, operation );
    if ( status != null )
      status.endBusy( operation, severity, message );
    if ( !m_disposed && m_busyOperation == null )
      getMouseCell().revalidateCursor();
  }

  /**************************************** clearBusyCursor **************************************/
  private static void clearBusyCursor( Scene scene, Object operation )
  {
    // restore the scene cursor only if no listener has claimed it for another operation
    if ( scene != null && operation != null && scene.getProperties().get( BUSY_CURSOR_OWNER ) == operation )
    {
      scene.getProperties().remove( BUSY_CURSOR_OWNER );
      if ( scene.getProperties().get( BUSY_CURSOR_OWNER ) == null && scene.getCursor() == Cursors.WAIT )
        scene.setCursor( Cursors.DEFAULT );
    }
  }

  /****************************************** toString *******************************************/
  /**
   * Returns a string representation of this table view including its ID and dimensions.
   * 
   * @return a string representation of this table view
   */
  @Override
  public String toString()
  {
    // return as string with id and dimensions
    return Utils.name( this ) + "[ID=" + getId() + " w=" + getWidth() + " h=" + getHeight() + "]";
  }

}
