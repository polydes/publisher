package com.polydes.publisher;

import java.awt.BorderLayout;
import java.awt.event.ActionEvent;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import javax.swing.AbstractAction;
import javax.swing.AbstractButton;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JPanel;

import org.apache.log4j.Logger;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import stencyl.app.comp.ButtonBarFactory;
import stencyl.app.comp.GroupButton;
import stencyl.app.comp.dg.DialogPanel;
import stencyl.app.comp.dg.StencylDialog;
import stencyl.app.comp.propsheet.DialogPanelWrapper;
import stencyl.app.comp.propsheet.PropertiesSheetBuilder;
import stencyl.app.comp.propsheet.PropertiesSheetBuilder.FieldBuilder;
import stencyl.app.comp.propsheet.PropertiesSheetSupport;
import stencyl.app.lnf.Theme;
import stencyl.core.api.datatypes.DataContext;
import stencyl.core.api.datatypes.DataType;
import stencyl.core.api.fs.Locations;
import stencyl.core.datatypes.Types;
import stencyl.core.io.FileHelper;
import stencyl.core.io.XmlHelper;
import stencyl.core.loc.LanguagePack;

import static stencyl.core.api.fs.LocationProvider.DefaultLocations.getPath;

public abstract class PromptDialog extends StencylDialog
{
	/*-------------------------------------*\
	 * Globals
	\*-------------------------------------*/ 

	private static LanguagePack lang = LanguagePack.get();
	private static final Logger log = Logger.getLogger(PromptDialog.class);

	public static final int WIDTH = 240;
	public static final int HEIGHT = 140;
	
	private AbstractButton okButton;
	
	private String persistenceKey;
	private boolean canceled;
	
	protected final <T> Property<T> property(String name)
	{
		return new DeclaredProperty<T>(name);
	}
	
//	public static final class Property<T>
//	{
//		/** The name of the field. Assigned automatically by reflection. */
//		private String id;
//		
//		/**
//		 * The label to display for this field. Assigned automatically by reflection if not specified,
//		 * but it's better to specify all labels using translated strings from a language pack.
//		 */
//		private String label;
//		
//		/** The type of the field. Assigned automatically by reflection, based on type parameter. */
//		private Class<T> javaType;
//		
//		/** The data type of the field. Assigned automatically by reflection, but may also be specified. */
//		private DataType<T> dataType;
//		
//		/** The default value of the field. Assigned automatically by reflection, but may also be specified. */
//		private T defaultValue;
//		
//		private T result;
//		
//		public Prompt(String label, Class<T> javaType)
//		{
//			this.label = label;
//			this.javaType = javaType;
//			this.dataType = Types.get().fromClass(javaType);
//			result = defaultValue = dataType.decode("");
//		}
//		
//		public Prompt(String label, DataType<T> dataType)
//		{
//			this.label = label;
//			this.javaType = dataType.javaType;
//			this.dataType = dataType;
//			result = defaultValue = dataType.decode("");
//		}
//		
//		public Prompt<T> withDefault(T defaultValue)
//		{
//			this.defaultValue = defaultValue;
//			return this;
//		}
//		
//		public T getResult()
//		{
//			return result;
//		}
//	}
	
	public static abstract class Property<T>
	{
		java.lang.reflect.Type propertyType;
		Field field;
		//Annotation[] annotations;
		String id;
		public final String name;
		
//		boolean optional;
//		boolean editorState;
//		Supplier<T> defaultValueGenerator;
//		T defaultValue;
		T result;
		
		public Property(String name, Class<T> propertyClass)
		{
			this.name = name;
		}
		
//		public Property<T> withDefaultValue(T defaultValue)
//		{
//			this.defaultValue = defaultValue;
//			return this;
//		}
		
		public Field getField()
		{
			return field;
		}
		
		@SuppressWarnings("unchecked")
		public Class<T> getPropertyClass()
		{
			if(propertyType instanceof ParameterizedType)
				return (Class<T>) ((ParameterizedType) propertyType).getRawType();
			else
				return (Class<T>) propertyType;
		}
		
		public java.lang.reflect.Type[] getGenericTypes()
		{
			if(propertyType instanceof ParameterizedType)
				return ((ParameterizedType) propertyType).getActualTypeArguments();
			else
				return null;
		}
		
		public java.lang.reflect.Type getPropertyType()
		{
			return propertyType;
		}
		
		public T getResult()
		{
			return result;
		}
	}
	
	class DeclaredProperty<T> extends Property<T>
	{
		public DeclaredProperty(String name)
		{
			super(name, null);
		}
		
		public void initializeTypeInfo(Field field)
		{
			java.lang.reflect.Type propertyTypeInfo = field.getGenericType();
			if(propertyTypeInfo instanceof Class) {
	            throw new RuntimeException("Missing type parameter.");
	        }
			this.field = field;
//			annotations = field.getAnnotations();
			propertyType = ((ParameterizedType) propertyTypeInfo).getActualTypeArguments()[0];
			id = field.getName();
			
//			if(!optional && defaultValueGenerator == null && defaultValue == null)
//			{
//				Class<?> cls = getPropertyClass();
//				defaultValueGenerator = (Supplier<T>) DefaultPropertyValues.defaultValueGenerators.get(cls);
//				if(defaultValueGenerator == null)
//					defaultValue = (T) DefaultPropertyValues.defaultValues.get(cls);
//			}
		}
	}
	
	/**
	 * Find all fields on this class and all superclasses and interfaces of this class,
	 * for which the field is or extends Property<?>.
	 */
	private static void initializeProperties(Object target, Map<String, Property<?>> propertyMap)
	{
		for(Field f : target.getClass().getDeclaredFields())
		{
			if(!Modifier.isStatic(f.getModifiers()) && Property.class.isAssignableFrom(f.getType()))
			{
				try
				{
					boolean wasAccessible = f.canAccess(target);
					if(!wasAccessible) f.trySetAccessible();
					Property<?> property = (Property<?>) f.get(target);
					if(!wasAccessible) f.setAccessible(false);
					
					if(property.field == null)
					{
						((DeclaredProperty<?>) property).initializeTypeInfo(f);
					}
					propertyMap.put(property.id, property);
				}
				catch(IllegalArgumentException | IllegalAccessException e)
				{
					throw new RuntimeException(e);
				}
			}
		}
		for(Field f : target.getClass().getFields())
		{
			if(!Modifier.isStatic(f.getModifiers()) && Property.class.isAssignableFrom(f.getType()))
			{
				if(propertyMap.containsKey(f.getName())) continue;
				
				try
				{
					Property<?> property = (Property<?>) f.get(target);
					if(property.field == null)
					{
						((DeclaredProperty<?>) property).initializeTypeInfo(f);
					}
					propertyMap.put(property.id, property);
				}
				catch(IllegalArgumentException | IllegalAccessException e)
				{
					throw new RuntimeException(e);
				}
			}
		}
	}
	
	private Map<String, Property<?>> propertyMap = new HashMap<>();
	
	/**
	 * The proxy map that maps from property IDs to property values.
	 * 
	 * This is used to conform to the expectations of PropertiesSheetSupport.
	 */
	private Map<String, Object> proxy;
	
	/*-------------------------------------*\
	 * Constructor
	\*-------------------------------------*/ 

	public PromptDialog(JFrame owner, String title)
	{
		super
		(
			owner, 
			title, 
			0, 0, 
			false
		);
	}
	
	protected final void persistForm(String persistenceKey)
	{
		this.persistenceKey = persistenceKey;
	}
	
	protected final void ready()
	{
		initializeProperties(this, propertyMap);
		
		add(createContentPanel(), BorderLayout.CENTER);
		
		setPreferredSize(null);
		pack();
		setVisible(true);
	}
	
	/*-------------------------------------*\
	 * Construct UI
	\*-------------------------------------*/ 

	@Override
	public final JComponent createContentPanel()
	{
		DialogPanel panel = new DialogPanel(Theme.EDITOR_BG_COLOR);
		
		proxy = new HashMap<String, Object>();
		
		pss = new PropertiesSheetSupport(new DialogPanelWrapper(panel), proxy);
		builder = pss.build();
		
		if(persistenceKey != null)
		{
			loadValuesFromFile();
		}
		
		createSheet(pss, builder);
		
		builder.finish();
		
		pss.addPropertyChangeListener(event -> {
			Property prop = propertyMap.get(event.getPropertyName());
			prop.result = event.getNewValue();
		});
		
		return panel;
	}

	private PropertiesSheetSupport pss;
	private PropertiesSheetBuilder builder;
	
	protected abstract void createSheet(PropertiesSheetSupport sheet, PropertiesSheetBuilder builder);

	protected final FieldBuilder field(Property<?> fromProperty)
	{
		return builder.field(fromProperty.id).label(fromProperty.name);
	}
	
	@Override
	public final JPanel createButtonPanel() 
	{
		okButton = new GroupButton(0);
		JButton cancelButton = new GroupButton(0);

		okButton.setAction
		(
			new AbstractAction(lang.get("globals.ok"))
			{
				@Override
				public void actionPerformed(ActionEvent e) 
				{
					if(persistenceKey != null)
					{
						saveValuesToFile();
					}
					
					pss.dispose();
					builder = null;
					pss = null;
					setVisible(false);
				}
			}
		);

		cancelButton.setAction
		(
			new AbstractAction(lang.get("globals.cancel")) 
			{
				@Override
				public void actionPerformed(ActionEvent e) 
				{
					cancel();
				}
			}
		);

		return ButtonBarFactory.createButtonBar
		(
			this,
			new AbstractButton[] {okButton, cancelButton},
			0
		);
	}
	
	public final boolean wasCanceled()
	{
		return canceled;
	}
	
	@Override
	public final void cancel()
	{
		canceled = true;
		
		pss.dispose();
		builder = null;
		pss = null;
		setVisible(false);
	}
	
	private void loadValuesFromFile()
	{
		if(persistenceKey == null)
		{
			return;
		}
		
		Path file = getPath(Locations.WS_PREFS, "persist-"+persistenceKey+".xml");
		if(!Files.exists(file))
		{
			return;
		}
		
		try
		{
			Document doc = FileHelper.readXMLFromFile(file);
			Element root = doc.getDocumentElement();
			for(Element propertyElement : XmlHelper.children(root))
			{
				Property property = propertyMap.get(propertyElement.getTagName());
				if(property == null)
				{
					log.warn(String.format(
						"No property with id \"%s\" in %s (loading from persist-%s.xml).",
						propertyElement.getTagName(),
						getClass().getName(),
						persistenceKey));
					continue;
				}
				
				DataType type = Types.get().fromClass(property.getPropertyClass());
				if(type == null)
				{
					log.error(String.format(
						"Unable to read property %s in %s -- no data type found for %s",
						property.id,
						getClass().getName(),
						property.getPropertyClass().getName()));
					continue;
				}
				proxy.put(property.id, property.result = type.decode(propertyElement.getAttribute("value"), DataContext.NO_CONTEXT));
			}
		}
		catch (IOException e)
		{
			log.error(e.getMessage(), e);
		}
	}

	private void saveValuesToFile()
	{
		if(persistenceKey == null)
		{
			return;
		}
		
		Path file = getPath(Locations.WS_PREFS, "persist-"+persistenceKey+".xml");
		
		try
		{
			Document doc = FileHelper.newDocument();
			Element root = doc.createElement("persistence");
			for(Property<?> property : propertyMap.values())
			{
				DataType<?> type = Types.get().fromClass(property.getPropertyClass());
				if(type == null)
				{
					log.error(String.format(
						"Unable to write property %s in %s -- no data type found for %s",
						property.id,
						getClass().getName(),
						property.getPropertyClass().getName()));
					continue;
				}
				
				Element propertyElement = doc.createElement(property.id);
				propertyElement.setAttribute("value", type.checkEncode(proxy.get(property.id), DataContext.NO_CONTEXT));
				root.appendChild(propertyElement);
			}
			doc.appendChild(root);
			FileHelper.writeXMLToFile(doc, file);
		}
		catch (IOException e)
		{
			log.error(e.getMessage(), e);
		}
	}
}