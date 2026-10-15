package com.polydes.publisher;

import java.awt.event.ActionEvent;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;

import javax.swing.*;

import org.apache.log4j.Logger;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

import com.jcraft.jsch.JSchException;
import com.polydes.publisher.FTPHelper.FTPConnectionType;
import stencyl.app.comp.datatypes.filepath.FilePathEditor;
import stencyl.app.comp.datatypes.selection.DropdownMappedSelectionEditor;
import stencyl.app.comp.propsheet.PropertiesSheetBuilder;
import stencyl.app.comp.propsheet.PropertiesSheetSupport;
import stencyl.core.api.fs.Locations;
import stencyl.core.datatypes.Types;
import stencyl.core.ext.app.AppExtension;
import stencyl.core.io.FileHelper;
import stencyl.core.io.XML;
import stencyl.core.io.XmlHelper;
import stencyl.core.lib.IProject;
import stencyl.sw.app.main.Menu;
import stencyl.sw.app.main.Menu.MenuAddon;

import static stencyl.core.api.fs.LocationProvider.DefaultLocations.getPath;
import static stencyl.core.util.PathHelper.extensionOf;

public class PublisherExtension extends AppExtension
{
	private static JFrame publisherWindow;
	
	private static final Logger log = Logger.getLogger(PublisherExtension.class);
	
	private static Map<String, Site> sites;

	@Override
	public void onLoad() {
		super.onLoad();

		Action a = new AbstractAction() {
			{
				putValue(Action.NAME, getInfo().getName());
			}
			@Override
			public void actionPerformed(ActionEvent e) {
				onMenuActivate();
			}
		};
		JMenuItem menuItem = new JMenuItem(a);

		getAddons().setAddon(Menu.EXTENSIONS_MENU_ADDON, (MenuAddon) ()->menuItem);
	}

	@Override
	public void onGameSave(IProject project) {

	}

	@Override
	public void onGameOpened(IProject project) {

	}

	@Override
	public void onGameClosed(IProject project) {
		dispose();
	}

	public void dispose()
	{
		if(publisherWindow != null)
		{
			publisherWindow.dispose();
			publisherWindow = null;
		}
		if(sites != null)
		{
			sites.clear();
			sites = null;
		}
	}
	
	public void onMenuActivate()
	{
		//for testing
		if(publisherWindow != null)
		{
			publisherWindow.dispose();
			publisherWindow = null;
		}
		
		if(publisherWindow == null)
		{
			publisherWindow = new JFrame("Publisher");
			
			JPanel panel = new JPanel();
			
			JButton publishButton = new JButton("Publish");
			publishButton.addActionListener(e -> {
				
				//TODO: Errors should be shown in dialogs, not logged
				
				if(sites == null) loadSites();
				
				if(sites == null)
				{
					log.warn("No sites loaded.");
					return;
				}
				
				//TODO: resulting dialog is too narrow, file form is squashed
				
				class UploadPrompt extends PromptDialog
				{
					Property<String> site = property("Site");
					Property<String> gameFile = property("Exported Game");
					Property<String> gameName = property("Game Name");
					{
						//TODO: in this case, per-game persistence may be better
						persistForm("com.polydes.publisher.upload");
						ready();
					}
					
					public UploadPrompt(JFrame owner) { super(owner, "Publish Game"); }

					@Override
					protected void createSheet(PropertiesSheetSupport sheet, PropertiesSheetBuilder builder)
					{
						var stringSelectionBuilder = DropdownMappedSelectionEditor.getBuilder(Types._StringSelection);

						var siteChooser = field(site)._editor(stringSelectionBuilder);
						for(Site site : sites.values())
						{
							siteChooser.option(site.getLabel(), site.getUrl());
						}
						siteChooser.add();

						field(gameFile)._editor(FilePathEditor.BUILDER).startFromSelected().validate(file -> {
							return extensionOf(file).equals("zip");
						}).add();

						field(gameName)._editor(Types._String).add();
					}
				};
				
				UploadPrompt prompt = new UploadPrompt(publisherWindow);
				
				if(!prompt.wasCanceled())
				{
					File exportedZipFile = new File(prompt.gameFile.getResult());
					if(!exportedZipFile.exists())
					{
						log.error(exportedZipFile.getAbsolutePath() + " doesn't exist.");
						return;
					}
					
					Site site = sites.get(prompt.site.getResult());
					if(site == null)
					{
						log.error("Site " + prompt.site.getResult() + " isn't configured.");
						return;
					}
					
					FTPHelper ftp = new FTPHelper(site.getHost(), site.getConnectionType(), site.getUsername(), site.getPassword());
					
					//TODO: progress dialogs
					String remotePath = site.getRoot() + exportedZipFile.getName();
					ftp.transfer(true, true, remotePath, prompt.gameFile.getResult());
					if(site.getConnectionType() == FTPConnectionType.SFTP)
					{
						try
						{
							String zipFileName = exportedZipFile.getName();
							String gameName = prompt.gameName.getResult();
							
							//TODO: errors in sendCommand should be brought to attention, not redirected to stderr.
							String result = ftp.sendCommand(
								site.getRoot(),
								"rm", "-fr", gameName, "&&",
								"mkdir", "-p", gameName, "&&",
								"unzip", zipFileName, "-d", gameName, "&&",
								"rm", zipFileName
							);
							
							System.out.println(result);
						}
						catch (JSchException | IOException e1)
						{
							e1.printStackTrace();
						}
					}
					
					ftp.disconnect();
					
					System.out.println("Finished");
				}
				
			});
			panel.add(publishButton);
			publisherWindow.setContentPane(panel);
			publisherWindow.pack();
			publisherWindow.setVisible(true);
		}
		else
		{
			//publisherWindow.pack();
			publisherWindow.setVisible(true);
		}
	}
	
	private void loadSites()
	{
		sites = new TreeMap<>();
		
		Path sourceFile = getPath(Locations.WS_PREFS, "publisher-sites.xml");
		if(Files.exists(sourceFile))
		{
			try
			{
				Document doc = FileHelper.readXMLFromFile(sourceFile);
				
				Element sitesElement = doc.getDocumentElement();
				for(Element siteElement : XmlHelper.children(sitesElement))
				{
					Site site = new Site();
			    	site.setUrl(XML.read(siteElement, "url"));
			    	if(siteElement.hasAttribute("sftp"))
			    		site.setConnectionType(FTPConnectionType.SFTP);
			    	else if(siteElement.hasAttribute("ftps"))
			    		site.setConnectionType(FTPConnectionType.FTPS);
			    	else if(siteElement.hasAttribute("ftp"))
			    		site.setConnectionType(FTPConnectionType.FTP);
			    	switch(site.getConnectionType())
			    	{
			    		case SFTP: site.setHost(XML.read(siteElement, "sftp")); break;
			    		case FTPS: site.setHost(XML.read(siteElement, "ftps")); break;
			    		case FTP: site.setHost(XML.read(siteElement, "ftp")); break;
			    	}
			    	
			    	site.setUsername(XML.read(siteElement, "username"));
			    	site.setPassword(XML.read(siteElement, "password"));
			    	site.setRoot(XML.read(siteElement, "root"));
			    	site.setLabel(XML.read(siteElement, "label"));
			    	
			    	if(!site.getRoot().endsWith("/"))
			    		site.setRoot(site.getRoot() + "/");
			    	
			    	sites.put(site.getUrl(), site);
				}
				
			}
			catch (IOException e)
			{
				log.error(e.getMessage(), e);
				sites = null;
			}
		}
	}
}