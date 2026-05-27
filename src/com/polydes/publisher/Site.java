package com.polydes.publisher;

import com.polydes.publisher.FTPHelper.FTPConnectionType;

public class Site
{
	private FTPConnectionType connectionType;
	private String url;
	private String host;
	private String username;
	private String password;
	private String root;
	private String label;
	
	public FTPConnectionType getConnectionType()
	{
		return connectionType;
	}
	
	public void setConnectionType(FTPConnectionType connectionType)
	{
		this.connectionType = connectionType;
	}
	
	public String getUrl()
	{
		return url;
	}
	
	public void setUrl(String url)
	{
		this.url = url;
	}
	
	public String getHost()
	{
		return host;
	}
	
	public void setHost(String host)
	{
		this.host = host;
	}
	
	public String getUsername()
	{
		return username;
	}
	
	public void setUsername(String username)
	{
		this.username = username;
	}
	
	public String getPassword()
	{
		return password;
	}
	
	public void setPassword(String password)
	{
		this.password = password;
	}
	
	public String getRoot()
	{
		return root;
	}
	
	public void setRoot(String root)
	{
		this.root = root;
	}
	
	public String getLabel()
	{
		return label;
	}
	
	public void setLabel(String label)
	{
		this.label = label;
	}
}