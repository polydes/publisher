package com.polydes.publisher;

import java.io.File;
import java.io.IOException;
import java.util.Map;
import java.util.TreeMap;

import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JPanel;

import org.apache.log4j.Logger;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

import com.jcraft.jsch.JSchException;
import com.polydes.common.data.types.Types;
import com.polydes.common.io.XML;
import com.polydes.common.ui.propsheet.PropertiesSheetBuilder;
import com.polydes.common.ui.propsheet.PropertiesSheetSupport;
import com.polydes.publisher.FTPHelper.FTPConnectionType;

import stencyl.core.lib.Game;
import stencyl.sw.ext.BaseExtension;
import stencyl.sw.ext.OptionsPanel;
import stencyl.sw.util.FileHelper;
import stencyl.sw.util.Locations;

public class PublisherExtension extends BaseExtension
{
	private static JFrame publisherWindow;
	
	private static final Logger log = Logger.getLogger(PublisherExtension.class);
	
	private static Map<String, Site> sites;
	
	/*
	 * Happens when StencylWorks launches. 
	 * 
	 * Avoid doing anything time-intensive in here, or it will
	 * slow down launch.
	 */
	@Override
	public void onStartup()
	{
		super.onStartup();
		
		isInMenu = true;
		menuName = "Publisher";
		
		isInGameCenter = false;
//		gameCenterName = "Publisher";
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
	
	/*
	 * Happens when the extension is told to display.
	 * 
	 * May happen multiple times during the course of the app. 
	 * 
	 * A good way to handle this is to make your extension a singleton.
	 */
	@Override
	public void onActivate()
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
						var siteChooser = field(site)._selection(Types._String);
						for(Site site : sites.values())
						{
							siteChooser.option(site.getLabel(), site.getUrl());
						}
						siteChooser.add();
						
						field(gameFile)._filePath().startFromSelected().validate(file -> {
							return file.getName().endsWith(".zip");
						}).add();
						
						field(gameName)._string().add();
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
		
		File sourceFile = new File(Locations.getPrefsDirectory(), "publisher-sites.xml");
		if(sourceFile.exists())
		{
			try
			{
				Document doc = FileHelper.readXMLFromFile(sourceFile);
				
				Element sitesElement = doc.getDocumentElement();
				for(Element siteElement : XML.children(sitesElement))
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

	/*
	 * Happens when StencylWorks closes.
	 *  
	 * Usually used to save things out.
	 */
	@Override
	public void onDestroy()
	{
	}
	
	@Override
	protected boolean hasOptions()
	{
		return false;
	}
	
	@Override
	public OptionsPanel onOptions()
	{
		return null;
	}
	
	@Override
	public JPanel onGameCenterActivate()
	{
		return null;
	}
	
	/*
	 * Happens when the extension is first installed.
	 */
	@Override
	public void onInstall()
	{
	}
	
	/*
	 * Happens when the extension is uninstalled.
	 * 
	 * Clean up files.
	 */
	@Override
	public void onUninstall()
	{
	}

	@Override
	public void onGameOpened(Game game)
	{
	}
	
	@Override
	public void onGameClosed(Game game)
	{
		dispose();
	}

	@Override
	public void onGameSave(Game game)
	{
	}
	
	@Override
	public void onGameBuild(Game game)
	{
	}
}